package dev.xgimitv.home.core.rank

import kotlin.math.pow

/** Recency-weighted launch counts: each launch scores `0.5^(age / halfLife)`, so frequency and recency both matter. */
object UsageRanker {
    const val DEFAULT_HALF_LIFE_MS: Long = 14L * 24 * 60 * 60 * 1000

    /**
     * Package names by descending score, ties by package name; only [installed] packages outside [exclude] appear.
     * An event from the future (clock skew) counts as happening now, never as a boost.
     */
    fun rank(
        events: List<LaunchEvent>,
        nowMs: Long,
        installed: Set<String>,
        exclude: Set<String>,
        limit: Int,
        halfLifeMs: Long = DEFAULT_HALF_LIFE_MS,
    ): List<String> {
        val scores = HashMap<String, Double>()
        for (e in events) {
            if (e.packageName !in installed || e.packageName in exclude) continue
            val ageMs = (nowMs - e.atMs).coerceAtLeast(0)
            scores.merge(e.packageName, 0.5.pow(ageMs.toDouble() / halfLifeMs), Double::plus)
        }
        return scores.entries
            .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }
    }
}
