package dev.xgimitv.home.core.probe

import dev.xgimitv.home.core.profile.ProfileRegistry
import dev.xgimitv.home.core.profile.profileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CapabilityProbeTest {
    private val withHdmi = ProfileRegistry.parse(profileJson("p", inputAction = "com.xgimi.action.hdmiPlayer"))
    private val withoutHdmi = ProfileRegistry.parse(profileJson("q"))

    private fun facts(
        hdmiHandlers: Int = 0,
        settings: Boolean = false,
        leanback: Set<String> = emptySet(),
        launcherOnly: Set<String> = emptySet(),
        home: List<String> = emptyList(),
    ) = ProbeFacts(hdmiHandlers, settings, leanback, launcherOnly, home)

    @Test
    fun emptyFactsGiveNoQuickActions() {
        assertEquals(emptySet(), CapabilityProbe.decide(facts(), withHdmi).quickActions)
    }

    @Test
    fun hdmiNeedsBothAProfileActionAndAHandler() {
        assertTrue(QuickAction.HDMI in CapabilityProbe.decide(facts(hdmiHandlers = 1), withHdmi).quickActions)
        assertFalse(QuickAction.HDMI in CapabilityProbe.decide(facts(hdmiHandlers = 0), withHdmi).quickActions)
        assertFalse(QuickAction.HDMI in CapabilityProbe.decide(facts(hdmiHandlers = 1), withoutHdmi).quickActions)
    }

    @Test
    fun settingsOnlyWhenResolvable() {
        assertTrue(QuickAction.SETTINGS in CapabilityProbe.decide(facts(settings = true), withoutHdmi).quickActions)
        assertFalse(QuickAction.SETTINGS in CapabilityProbe.decide(facts(settings = false), withoutHdmi).quickActions)
    }

    @Test
    fun seedsAppsThatOnlyHaveALauncherEntry() {
        val caps = CapabilityProbe.decide(
            facts(leanback = setOf("shown"), launcherOnly = setOf("shown", "com.xgimi.filemanager")),
            withoutHdmi,
        )
        assertEquals(setOf("com.xgimi.filemanager"), caps.seedPackages)
    }

    @Test
    fun neverSeedsFactoryOrAgingTestPackages() {
        val caps = CapabilityProbe.decide(
            facts(launcherOnly = setOf("com.xgimi.minitvfactory", "com.xgimi.burnin", "com.xgimi.filemanager")),
            withoutHdmi,
        )
        assertEquals(setOf("com.xgimi.filemanager"), caps.seedPackages)
    }

    @Test
    fun homeCandidatesArePassedThroughInOrder() {
        val caps = CapabilityProbe.decide(facts(home = listOf("x/.A", "y/.B")), withoutHdmi)
        assertEquals(listOf("x/.A", "y/.B"), caps.homeCandidates)
    }
}
