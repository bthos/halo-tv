package dev.xgimitv.home.core.home

/**
 * One scrolling rule for the room column (window of 5) and the Журнал list (window of 6): focus stays inside a window
 * of [size] rows, the window moves only when focus leaves it, and nothing wraps.
 */
data class Viewport(val total: Int, val size: Int, val focus: Int, val first: Int) {
    /** Indices of the rows on screen; empty for an empty list. */
    val visible: IntRange get() = first until minOf(first + size, total)

    /** `7 из 50`. */
    val positionText: String get() = "${if (total == 0) 0 else focus + 1} из $total"

    fun moved(delta: Int): Viewport {
        if (total == 0) return this
        val next = (focus + delta).coerceIn(0, total - 1)
        val top = when {
            next < first -> next
            next >= first + size -> next - size + 1
            else -> first
        }
        return copy(focus = next, first = top)
    }

    companion object {
        /** A window restored at [first], moved only as far as it takes to show [focus]. */
        fun at(total: Int, size: Int, focus: Int, first: Int): Viewport {
            if (total == 0) return of(0, size)
            val on = focus.coerceIn(0, total - 1)
            val top = first.coerceIn(0, maxOf(0, total - size)).coerceIn(maxOf(0, on - size + 1), on)
            return Viewport(total, size, on, top)
        }

        fun of(total: Int, size: Int): Viewport = Viewport(total, size, focus = 0, first = 0)
    }
}
