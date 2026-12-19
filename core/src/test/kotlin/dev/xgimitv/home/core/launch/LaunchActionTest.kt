package dev.xgimitv.home.core.launch

import dev.xgimitv.home.core.probe.Capabilities
import dev.xgimitv.home.core.probe.QuickAction
import dev.xgimitv.home.core.profile.ProfileRegistry
import dev.xgimitv.home.core.profile.profileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LaunchActionTest {
    @Test
    fun parsesTheThreeKinds() {
        assertEquals(LaunchAction.App("org.xbmc.kodi"), LaunchAction.parse("app:org.xbmc.kodi"))
        assertEquals(LaunchAction.Input("hdmi1"), LaunchAction.parse("input:hdmi1"))
        assertEquals(LaunchAction.Uri("https://example.com/x"), LaunchAction.parse("intent:https://example.com/x"))
    }

    @Test
    fun inputNamesAreNormalisedAndWhitespaceTrimmed() {
        assertEquals(LaunchAction.Input("hdmi2"), LaunchAction.parse("  input:HDMI2 "))
    }

    @Test
    fun malformedTextIsNullNotAnException() {
        for (bad in listOf("", "app:", "input:", "input:hdmi9", "intent:", "bogus:x", "no-colon")) {
            assertNull(LaunchAction.parse(bad), "should reject: '$bad'")
        }
    }

    private val profileWithHdmi = ProfileRegistry.parse(profileJson("p", inputAction = "com.xgimi.action.hdmiPlayer"))
    private val profileWithout = ProfileRegistry.parse(profileJson("q"))

    private fun caps(vararg q: QuickAction) =
        Capabilities(quickActions = q.toSet(), seedPackages = emptySet(), homeCandidates = emptyList())

    @Test
    fun hdmiUsesTheProfileIntentOnlyWhenTheProbeSawItResolve() {
        val route = InputResolver.resolve(LaunchAction.Input("hdmi1"), profileWithHdmi, caps(QuickAction.HDMI))
        assertEquals(InputRoute.ProfileIntent("com.xgimi.action.hdmiPlayer", null), route)
    }

    @Test
    fun hdmiFallsBackToTvInputWhenTheIntentDoesNotResolve() {
        assertEquals(InputRoute.TvInput("hdmi1"), InputResolver.resolve(LaunchAction.Input("hdmi1"), profileWithHdmi, caps()))
    }

    @Test
    fun hdmiFallsBackToTvInputWhenTheProfileHasNoAction() {
        assertEquals(
            InputRoute.TvInput("hdmi3"),
            InputResolver.resolve(LaunchAction.Input("hdmi3"), profileWithout, caps(QuickAction.HDMI)),
        )
    }

    @Test
    fun avNeverUsesTheHdmiPlayerIntent() {
        assertEquals(InputRoute.TvInput("av"), InputResolver.resolve(LaunchAction.Input("av"), profileWithHdmi, caps(QuickAction.HDMI)))
    }
}
