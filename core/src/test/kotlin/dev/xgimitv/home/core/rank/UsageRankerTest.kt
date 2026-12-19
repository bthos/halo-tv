package dev.xgimitv.home.core.rank

import kotlin.test.Test
import kotlin.test.assertEquals

class UsageRankerTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    private fun at(pkg: String, daysAgo: Double) = LaunchEvent(pkg, now - (daysAgo * day).toLong())

    private fun rank(
        events: List<LaunchEvent>,
        installed: Set<String> = events.map { it.packageName }.toSet(),
        exclude: Set<String> = emptySet(),
        limit: Int = 8,
    ) = UsageRanker.rank(events, nowMs = now, installed = installed, exclude = exclude, limit = limit)

    @Test
    fun noHistoryMeansAnEmptyRow() {
        assertEquals(emptyList(), rank(emptyList(), installed = setOf("a")))
    }

    @Test
    fun recentUseBeatsOldUse() {
        assertEquals(listOf("new", "old"), rank(listOf(at("old", 30.0), at("new", 1.0))))
    }

    @Test
    fun repeatedUseCanBeatOneVeryRecentLaunch() {
        // 5 launches ten days ago ~ 3.05 points, one launch now = 1.0 point (14-day half-life).
        val events = List(5) { at("often", 10.0) } + at("once", 0.0)
        assertEquals(listOf("often", "once"), rank(events))
    }

    @Test
    fun identicalScoresAreOrderedByPackageName() {
        assertEquals(listOf("a", "b"), rank(listOf(at("b", 1.0), at("a", 1.0))))
    }

    @Test
    fun uninstalledAndExcludedPackagesNeverAppear() {
        val events = listOf(at("gone", 0.0), at("hidden", 0.0), at("self", 0.0), at("kept", 5.0))
        assertEquals(
            listOf("kept"),
            rank(events, installed = setOf("hidden", "self", "kept"), exclude = setOf("hidden", "self")),
        )
    }

    @Test
    fun limitCapsTheRow() {
        val events = (1..10).map { at("p$it", it.toDouble()) }
        assertEquals(3, rank(events, limit = 3).size)
    }

    @Test
    fun eventsFromTheFutureCountAsNowNotAsABoost() {
        // Clock skew: a single event 30 days ahead must not outrank two events that happened now.
        val events = listOf(at("skewed", -30.0), at("honest", 0.0), at("honest", 0.0))
        assertEquals(listOf("honest", "skewed"), rank(events))
    }
}
