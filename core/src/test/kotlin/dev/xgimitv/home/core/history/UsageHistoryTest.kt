package dev.xgimitv.home.core.history

import dev.xgimitv.home.core.TestTime.DAY
import dev.xgimitv.home.core.rank.LaunchEvent
import kotlin.test.Test
import kotlin.test.assertEquals

/** Usage history now produces sentences on the wall, so it has an off switch, a retention limit and stays on the device (Q-4). */
class UsageHistoryTest {
    private val now = 1_800_000_000_000L

    @Test
    fun retentionIsThirtyDays() {
        assertEquals(30, UsageHistory.RETENTION_DAYS)
    }

    @Test
    fun eventsOlderThanThirtyDaysArePrunedAndRecentOnesKept() {
        val old = LaunchEvent("old", now - 31 * DAY)
        val edge = LaunchEvent("recent", now - 29 * DAY)
        val fresh = LaunchEvent("fresh", now)
        assertEquals(listOf(edge, fresh), UsageHistory.prune(listOf(old, edge, fresh), now))
    }

    @Test
    fun recordingAddsTheEventAndPrunesInOneStep() {
        val old = LaunchEvent("old", now - 40 * DAY)
        val added = LaunchEvent("new", now)
        assertEquals(listOf(added), UsageHistory.record(listOf(old), added, enabled = true, nowMs = now))
    }

    @Test
    fun withSuggestionsOffNothingIsRecorded() {
        val kept = listOf(LaunchEvent("a", now - DAY))
        assertEquals(kept, UsageHistory.record(kept, LaunchEvent("b", now), enabled = false, nowMs = now))
    }
}
