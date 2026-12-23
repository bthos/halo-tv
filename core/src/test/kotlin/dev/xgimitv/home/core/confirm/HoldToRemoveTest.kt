package dev.xgimitv.home.core.confirm

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HoldToRemoveTest {
    private val hold = HoldToRemove()

    @Test
    fun aShortPressOpensAndALaterReleaseDoesNothing() {
        assertTrue(hold.press(repeat = 0, atMs = 1_000))
        assertTrue(hold.release(1_100))
        hold.press(0, 2_000)
        assertFalse(hold.release(2_000 + HoldToRemove.TAP_MS))
    }

    @Test
    fun theReleaseOfACompletedHoldNeitherOpensNorCompletesAgain() {
        hold.press(0, 1_000)
        assertFalse(hold.press(repeat = 1, atMs = 1_500))
        assertTrue(hold.complete())
        assertFalse(hold.complete())
        assertFalse(hold.release(2_600))
    }

    @Test
    fun aPressThatBeganElsewhereOrLostFocusCountsForNothing() {
        // The key still repeating after a removal moved focus here.
        assertFalse(hold.press(repeat = 3, atMs = 1_000))
        assertFalse(hold.complete())
        assertFalse(hold.release(1_010))
        hold.press(0, 2_000)
        hold.cancel()
        assertFalse(hold.complete())
        assertFalse(hold.release(2_050))
    }
}
