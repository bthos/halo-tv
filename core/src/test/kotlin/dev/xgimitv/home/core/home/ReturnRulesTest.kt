package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** HOME in front against HOME from elsewhere (AC-5), and the wake that must end on Home (AC-23). */
class ReturnRulesTest {
    @Test
    fun homeInFrontGoesHome() {
        assertTrue(ReturnRules.homeGoesHome(focused = true, focusedForMs = 500))
        assertTrue(ReturnRules.homeGoesHome(focused = true, focusedForMs = 3_600_000))
    }

    @Test
    fun homeWithoutFocusKeepsThePosition() {
        assertFalse(ReturnRules.homeGoesHome(focused = false, focusedForMs = 3_600_000))
    }

    @Test
    fun homeRightAfterFocusComesBackKeepsThePosition() {
        // The panel HOME has just closed hands focus back before the intent arrives.
        assertFalse(ReturnRules.homeGoesHome(focused = true, focusedForMs = 0))
        assertFalse(ReturnRules.homeGoesHome(focused = true, focusedForMs = 499))
    }

    @Test
    fun aWakeWithACardLandsHomeOnlyForTheReturnItCauses() {
        assertTrue(ReturnRules.wakeLandsHome(cardWakeAtMs = 100_000, nowMs = 100_200))
        assertFalse(ReturnRules.wakeLandsHome(cardWakeAtMs = null, nowMs = 100_200), "no card was on the wall")
        assertFalse(ReturnRules.wakeLandsHome(cardWakeAtMs = 100_000, nowMs = 160_000), "a later return from an app")
        assertFalse(ReturnRules.wakeLandsHome(cardWakeAtMs = 100_000, nowMs = 105_000))
    }
}
