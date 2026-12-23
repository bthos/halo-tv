package dev.xgimitv.home.tools.handover

import dev.xgimitv.home.core.profile.DeviceProfile
import dev.xgimitv.home.core.profile.HomeStrategy
import dev.xgimitv.home.core.profile.ProfileRegistry
import dev.xgimitv.home.core.system.AccessibilitySettings
import dev.xgimitv.home.core.system.KeepList
import dev.xgimitv.home.core.system.LauncherIds

/** One adb call. [command] is what follows `adb`; [mutating] steps change the device. */
data class AdbStep(val label: String, val command: String, val mutating: Boolean)

/** [steps] in order, [rollback] in the order they must be run to undo them (already reversed). */
data class HandoverPlan(val steps: List<AdbStep>, val rollback: List<AdbStep>, val warnings: List<String>)

/** Raw `Settings.Secure` values read from the device; null when the setting is not set. */
data class DeviceState(val services: String?, val enabled: String?)

data class PlanOptions(val force: Boolean = false, val apk: String = "launcher.apk")

sealed interface PlanResult {
    data class Ready(val plan: HandoverPlan) : PlanResult

    data class Refused(val reason: String) : PlanResult
}

/**
 * Turns a device profile and the observed device state into the adb steps that make the launcher the home, plus the
 * steps that undo them. The safety rules are the point (D-4): nothing here is a convention a profile can talk its way past.
 */
object HandoverPlanner {
    private const val PROJECTIVY = "com.spocky.projengmenu"
    private const val SERVICES_KEY = "enabled_accessibility_services"
    private const val ENABLED_KEY = "accessibility_enabled"

    fun plan(profile: DeviceProfile, state: DeviceState, options: PlanOptions): PlanResult {
        if (profile.id == ProfileRegistry.GENERIC_ID && !options.force) {
            return PlanResult.Refused("Unknown device: only the generic profile matched. Add a profile for it, or re-run with --force.")
        }
        val strategy = profile.home.strategy
        val removes = strategy == HomeStrategy.DISABLE_USER || strategy == HomeStrategy.UNINSTALL_USER
        if (removes) {
            val stock = profile.home.stockPkgs
            if (stock.isEmpty()) return PlanResult.Refused("Strategy '${strategy.json}' needs stock_pkgs, and the profile lists none.")
            val locked = stock.filter { it in KeepList.builtin || it in profile.protectedPackages }
            if (locked.isNotEmpty()) return PlanResult.Refused("Refusing to remove protected package(s): ${locked.joinToString()}.")
            if (profile.home.directBootAware) {
                return PlanResult.Refused("The stock home is direct-boot aware: removing it leaves a black screen with no ADB access.")
            }
        }

        val steps = mutableListOf(AdbStep("Install the launcher", "install -r ${options.apk}", mutating = true))
        val undo = mutableListOf<AdbStep>() // in the order the steps were added; reversed at the end
        val warnings = mutableListOf<String>()

        val listener = "${LauncherIds.PACKAGE}/${LauncherIds.MEDIA_LISTENER}"
        steps += AdbStep("Let the launcher see paused media (it reads no notifications)", "shell cmd notification allow_listener $listener", mutating = true)
        undo += AdbStep("Withdraw the media-session access", "shell cmd notification disallow_listener $listener", mutating = true)

        when (strategy) {
            HomeStrategy.KEEP_STOCK -> Unit

            HomeStrategy.REDIRECT_ONLY -> redirect(state, steps, undo)

            HomeStrategy.DISABLE_USER -> for (pkg in profile.home.stockPkgs) {
                steps += AdbStep("Disable $pkg for user 0", "shell pm disable-user --user 0 $pkg", mutating = true)
                undo += AdbStep("Re-enable $pkg", "shell pm enable $pkg", mutating = true)
            }

            HomeStrategy.UNINSTALL_USER -> for (pkg in profile.home.stockPkgs) {
                steps += AdbStep("Uninstall $pkg for user 0, keeping its data", "shell pm uninstall -k --user 0 $pkg", mutating = true)
                undo += AdbStep("Reinstall $pkg", "shell cmd package install-existing $pkg", mutating = true)
            }
        }

        if (strategy != HomeStrategy.KEEP_STOCK && state.services.orEmpty().contains("$PROJECTIVY/")) {
            warnings += "Projectivy's accessibility service is enabled and also listens for the HOME key; " +
                "if HOME still opens Projectivy, turn its home-key option off or disable its service."
        }
        return PlanResult.Ready(HandoverPlan(steps, undo.reversed(), warnings))
    }

    /** Appends our service to the existing list (never overwrites it) and remembers how to put the old value back. */
    private fun redirect(state: DeviceState, steps: MutableList<AdbStep>, undo: MutableList<AdbStep>) {
        if (AccessibilitySettings.isEnabled(state.services, LauncherIds.PACKAGE, LauncherIds.HOME_KEY_SERVICE)) return
        val merged = AccessibilitySettings.add(state.services, LauncherIds.PACKAGE, LauncherIds.HOME_KEY_SERVICE)
        steps += AdbStep("Add the home-key service to the enabled list", "shell settings put secure $SERVICES_KEY $merged", mutating = true)
        undo += restore(SERVICES_KEY, state.services)
        if (state.enabled != "1") {
            steps += AdbStep("Turn accessibility on", "shell settings put secure $ENABLED_KEY 1", mutating = true)
            undo += restore(ENABLED_KEY, state.enabled)
        }
    }

    internal fun restore(key: String, previous: String?): AdbStep =
        if (previous == null || previous.isBlank() || previous == "null") {
            AdbStep("Delete $key (it was not set)", "shell settings delete secure $key", mutating = true)
        } else {
            AdbStep("Restore $key", "shell settings put secure $key $previous", mutating = true)
        }
}
