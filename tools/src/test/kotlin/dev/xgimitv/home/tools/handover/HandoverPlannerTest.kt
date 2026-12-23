package dev.xgimitv.home.tools.handover

import dev.xgimitv.home.core.profile.DeviceProfile
import dev.xgimitv.home.core.profile.ProfileRegistry
import dev.xgimitv.home.core.system.LauncherIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HandoverPlannerTest {
    private val projectivy =
        "com.spocky.projengmenu/com.spocky.projengmenu.services.ProjectivyAccessibilityService" // read from the XK03H
    private val ours = "${LauncherIds.PACKAGE}/${LauncherIds.HOME_KEY_SERVICE}"

    private fun profile(
        strategy: String,
        stock: List<String> = listOf("com.example.stockhome"),
        protectedPkgs: List<String> = emptyList(),
        directBootAware: Boolean = false,
        id: String = "test",
    ): DeviceProfile {
        fun arr(xs: List<String>) = xs.joinToString(",", "[", "]") { "\"$it\"" }
        return ProfileRegistry.parse(
            """{"schema":1,"id":"$id","match":{},"home":{"strategy":"$strategy","stock_pkgs":${arr(stock)},"direct_boot_aware":$directBootAware},"input":{},"protected":${arr(protectedPkgs)}}""",
        )
    }

    private fun state(services: String? = null, enabled: String? = null) = DeviceState(services, enabled)

    private fun ready(p: DeviceProfile, s: DeviceState = state(), o: PlanOptions = PlanOptions()): HandoverPlan =
        assertIs<PlanResult.Ready>(HandoverPlanner.plan(p, s, o)).plan

    private fun refused(p: DeviceProfile, s: DeviceState = state(), o: PlanOptions = PlanOptions()): String =
        assertIs<PlanResult.Refused>(HandoverPlanner.plan(p, s, o)).reason

    @Test
    fun keepStockOnlyInstallsTheAppAndGrantsTheMediaAccessItCanTakeBack() {
        val plan = ready(profile("keep-stock"))
        val listener = "dev.xgimitv.home/dev.xgimitv.home.MediaAccessService"
        assertEquals(2, plan.steps.size)
        assertTrue(plan.steps.first().command.startsWith("install"))
        assertEquals("shell cmd notification allow_listener $listener", plan.steps.last().command)
        assertEquals(listOf("shell cmd notification disallow_listener $listener"), plan.rollback.map { it.command })
    }

    @Test
    fun redirectOnlyNeverDisablesOrUninstallsAnything() {
        val plan = ready(profile("redirect-only"))
        assertTrue(plan.steps.none { "pm disable" in it.command || "pm uninstall" in it.command })
    }

    @Test
    fun redirectOnlyAppendsToTheExistingAccessibilityServicesAndRollbackRestoresThem() {
        val plan = ready(profile("redirect-only"), state(services = projectivy, enabled = "1"))
        val put = plan.steps.single { "enabled_accessibility_services" in it.command }
        assertTrue(projectivy in put.command && ours in put.command, "both services must be kept: ${put.command}")
        assertTrue(plan.rollback.any { "settings put secure enabled_accessibility_services $projectivy" in it.command })
    }

    @Test
    fun rollbackDeletesTheSettingWhenItWasNotSetBefore() {
        val plan = ready(profile("redirect-only"), state(services = null, enabled = null))
        assertTrue(plan.rollback.any { "settings delete secure enabled_accessibility_services" in it.command })
        assertTrue(plan.rollback.any { "settings delete secure accessibility_enabled" in it.command })
    }

    @Test
    fun warnsWhenProjectivyAlreadyHoldsTheHomeKey() {
        val plan = ready(profile("redirect-only"), state(services = projectivy, enabled = "1"))
        assertTrue(plan.warnings.any { "Projectivy" in it })
    }

    @Test
    fun unknownDeviceIsRefusedUnlessForced() {
        val generic = profile("keep-stock", stock = emptyList(), id = "generic")
        refused(generic)
        ready(generic, o = PlanOptions(force = true))
    }

    @Test
    fun disableUserInstallsBeforeItDisablesAndRollbackReEnables() {
        val plan = ready(profile("disable-user"))
        val install = plan.steps.indexOfFirst { it.command.startsWith("install") }
        val disable = plan.steps.indexOfFirst { "pm disable-user --user 0 com.example.stockhome" in it.command }
        assertTrue(install in 0 until disable, "the replacement must exist before the stock home goes away")
        assertTrue(plan.rollback.any { "pm enable com.example.stockhome" in it.command })
    }

    @Test
    fun uninstallUserRollbackReinstallsTheExistingPackage() {
        val plan = ready(profile("uninstall-user"))
        assertTrue(plan.steps.any { "pm uninstall -k --user 0 com.example.stockhome" in it.command })
        assertTrue(plan.rollback.any { "cmd package install-existing com.example.stockhome" in it.command })
    }

    @Test
    fun refusesToRemoveAProtectedPackage() {
        refused(profile("disable-user", stock = listOf("com.xgimi.xrmservice"))) // built-in keep-list
        refused(profile("uninstall-user", protectedPkgs = listOf("com.example.stockhome"))) // profile keep-list
    }

    @Test
    fun refusesToRemoveADirectBootAwareStockHome() {
        val reason = refused(profile("disable-user", directBootAware = true))
        assertTrue("direct" in reason.lowercase(), reason)
    }

    @Test
    fun refusesARemovalStrategyWithNoStockPackages() {
        refused(profile("disable-user", stock = emptyList()))
    }
}
