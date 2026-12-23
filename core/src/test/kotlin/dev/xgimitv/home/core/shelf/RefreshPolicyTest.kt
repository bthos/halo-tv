package dev.xgimitv.home.core.shelf

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.HOUR
import dev.xgimitv.home.core.TestTime.MIN
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** media-shelf AC-1, AC-20, AC-21: when the shelf may touch the network, and what a failure leaves behind. */
class RefreshPolicyTest {
    private val now = TestTime.EVENING
    private val idle = Situation(firstFrameDrawn = true, launcherVisible = true, shelfFocused = false, quiet = false)

    private fun due(kind: FeedKind, agoMs: Long?, s: Situation = idle, opened: Boolean = false) =
        RefreshPolicy.due(kind, agoMs?.let { now - it }, now, s, opened)

    @Test
    fun nothingIsDueBeforeTheFirstFrame() {
        val cold = idle.copy(firstFrameDrawn = false)
        for (kind in FeedKind.entries) {
            assertFalse(due(kind, null, cold), "$kind")
            assertFalse(due(kind, null, cold, opened = true), "$kind opened")
        }
    }

    @Test
    fun backgroundRefreshWaitsWhileTheShelfIsFocused() {
        for (kind in FeedKind.entries) {
            assertTrue(due(kind, null), "$kind never fetched")
            assertFalse(due(kind, null, idle.copy(shelfFocused = true)), "$kind focused")
            assertFalse(due(kind, null, idle.copy(launcherVisible = false)), "$kind hidden")
        }
    }

    @Test
    fun intervals() {
        assertFalse(due(FeedKind.NOW_NEXT, 14 * MIN))
        assertTrue(due(FeedKind.NOW_NEXT, 15 * MIN))
        for (kind in listOf(FeedKind.CATALOGUE, FeedKind.TMDB, FeedKind.PLAYLIST)) {
            assertFalse(due(kind, 6 * HOUR - MIN), "$kind")
            assertTrue(due(kind, 6 * HOUR), "$kind")
        }
    }

    @Test
    fun openingARow() {
        val onScreen = idle.copy(shelfFocused = true)
        assertTrue(due(FeedKind.NOW_NEXT, MIN, onScreen, opened = true))
        assertFalse(due(FeedKind.CATALOGUE, HOUR, onScreen, opened = true))
        assertTrue(due(FeedKind.CATALOGUE, 6 * HOUR, onScreen, opened = true))
        assertTrue(due(FeedKind.TMDB, null, onScreen, opened = true))
    }

    @Test
    fun nothingRunsInQuietModes() {
        for (kind in FeedKind.entries) {
            assertFalse(due(kind, null, idle.copy(quiet = true)), "$kind")
            assertFalse(due(kind, null, idle.copy(quiet = true), opened = true), "$kind opened")
        }
    }

    @Test
    fun aFailedRefreshKeepsTheCache() {
        val fresh = Feed<String>().after("rows", now)
        assertEquals(Feed("rows", refreshedAtMs = now, failing = false), fresh)

        val failed = fresh.after(null, now + HOUR)
        assertEquals(Feed("rows", refreshedAtMs = now, failing = true), failed)

        assertEquals(Feed("new", refreshedAtMs = now + 2 * HOUR, failing = false), failed.after("new", now + 2 * HOUR))
    }
}
