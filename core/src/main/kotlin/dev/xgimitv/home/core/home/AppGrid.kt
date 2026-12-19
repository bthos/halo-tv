package dev.xgimitv.home.core.home

import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.rank.UsageRanker

enum class AppOrder { USAGE, ALPHA }

/** S3 Приложения: ranked once per wake, A-Я on request; hidden apps and the launcher itself are never listed. */
object AppGrid {
    /**
     * [installed] maps package to the label to show. [AppOrder.USAGE] lists used apps by [UsageRanker] and the rest A-Я;
     * [AppOrder.ALPHA] is plain A-Я, which puts Latin names before Cyrillic ones.
     */
    fun order(
        installed: Map<String, String>,
        hidden: Set<String>,
        exclude: Set<String>,
        events: List<LaunchEvent>,
        nowMs: Long,
        order: AppOrder,
    ): List<AppItem> {
        val listed = installed.filterKeys { it !in hidden && it !in exclude }
        val alphabetical = compareBy<String>({ listed.getValue(it).lowercase() }, { it })
        val used = if (order == AppOrder.USAGE) {
            UsageRanker.rank(events, nowMs, listed.keys, emptySet(), limit = listed.size)
        } else {
            emptyList()
        }
        val rest = (listed.keys - used.toSet()).sortedWith(alphabetical)
        return (used + rest).map { AppItem("app:$it", listed.getValue(it), it) }
    }
}
