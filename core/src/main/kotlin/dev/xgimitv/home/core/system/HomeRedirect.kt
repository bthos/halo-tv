package dev.xgimitv.home.core.system

/** One activity that answers HOME. [activity] is the class its window reports. */
data class HomeCandidate(val packageName: String, val activity: String, val system: Boolean, val priority: Int)

/** When the accessibility service puts the launcher in front of the stock home. */
object HomeRedirect {
    /**
     * The stock home screens: system HOME activities other than ours. A negative priority marks a fallback such as
     * Settings' `FallbackHome`, which stands in before the user is unlocked and is never redirected.
     */
    fun systemHomes(candidates: List<HomeCandidate>, own: String): List<HomeCandidate> =
        candidates.filter { it.system && it.priority >= 0 && it.packageName != own }

    /** A system home with a raised priority answers HOME even when another app holds the home role. */
    fun outranked(candidates: List<HomeCandidate>, own: String): Boolean = systemHomes(candidates, own).any { it.priority > 0 }

    /** Only the stock home screen itself: its package's other windows (panels, settings, dialogs) are left alone. */
    fun isStockHome(packageName: String?, window: String?, homes: List<HomeCandidate>): Boolean =
        homes.any { it.packageName == packageName && it.activity == window }
}

/** Bounds the redirects in a short span, so a stock home that keeps coming back cannot make a loop. */
class RedirectGuard(private val limit: Int = 3, private val windowMs: Long = 10_000) {
    private val recent = ArrayDeque<Long>()

    fun allow(nowMs: Long): Boolean {
        while (recent.isNotEmpty() && nowMs - recent.first() >= windowMs) recent.removeFirst()
        if (recent.size >= limit) return false
        recent.addLast(nowMs)
        return true
    }
}
