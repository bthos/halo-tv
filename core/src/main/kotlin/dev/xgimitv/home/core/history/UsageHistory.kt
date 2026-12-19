package dev.xgimitv.home.core.history

import dev.xgimitv.home.core.rank.LaunchEvent

/**
 * Launch history now prints sentences on the wall (the Tip's receipt), so it has an off switch, a retention limit
 * and stays on the device. Pure functions: the adapter stores the list.
 */
object UsageHistory {
    const val RETENTION_DAYS = 30
    private const val RETENTION_MS = RETENTION_DAYS * 24L * 60 * 60 * 1000

    /** Events not older than [RETENTION_DAYS] at [nowMs], in their original order. */
    fun prune(events: List<LaunchEvent>, nowMs: Long): List<LaunchEvent> = events.filter { nowMs - it.atMs <= RETENTION_MS }

    /** Adds [event] and prunes in one step; with suggestions off ([enabled] false) nothing is recorded and [events] come back as they are. */
    fun record(events: List<LaunchEvent>, event: LaunchEvent, enabled: Boolean, nowMs: Long): List<LaunchEvent> =
        if (enabled) prune(events + event, nowMs) else events
}
