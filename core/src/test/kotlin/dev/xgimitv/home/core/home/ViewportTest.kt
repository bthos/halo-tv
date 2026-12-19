package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertEquals

/** One scrolling rule for the room column (window of 5) and the Журнал list (window of 6, Q-11): focus stays in view, nothing wraps. */
class ViewportTest {
    @Test
    fun aListThatFitsNeverScrolls() {
        var v = Viewport.of(total = 4, size = 5)
        repeat(6) { v = v.moved(+1) }
        assertEquals(3, v.focus)
        assertEquals(0, v.first)
        assertEquals(0..3, v.visible)
    }

    @Test
    fun theWindowFollowsFocusDownOnlyWhenFocusLeavesIt() {
        var v = Viewport.of(total = 8, size = 5)
        repeat(4) { v = v.moved(+1) }
        assertEquals(4, v.focus)
        assertEquals(0..4, v.visible)
        v = v.moved(+1)
        assertEquals(5, v.focus)
        assertEquals(1..5, v.visible)
        repeat(10) { v = v.moved(+1) }
        assertEquals(7, v.focus, "no wrap at the end")
        assertEquals(3..7, v.visible)
    }

    @Test
    fun movingBackUpScrollsOnlyWhenFocusReachesTheTopOfTheWindow() {
        var v = Viewport.of(total = 8, size = 5)
        repeat(7) { v = v.moved(+1) }
        repeat(3) { v = v.moved(-1) }
        assertEquals(4, v.focus)
        assertEquals(3..7, v.visible)
        v = v.moved(-1).moved(-1)
        assertEquals(2, v.focus)
        assertEquals(2..6, v.visible)
        repeat(10) { v = v.moved(-1) }
        assertEquals(0, v.focus, "no wrap at the start")
        assertEquals(0..4, v.visible)
    }

    @Test
    fun theLogListReachesEntriesPastTheSixthAndSaysWhere() {
        var v = Viewport.of(total = 50, size = 6)
        repeat(49) { v = v.moved(+1) }
        assertEquals(49, v.focus)
        assertEquals(44..49, v.visible)
        assertEquals("50 из 50", v.positionText)
        assertEquals("1 из 50", Viewport.of(total = 50, size = 6).positionText)
    }

    @Test
    fun anEmptyListHasNothingToFocus() {
        val v = Viewport.of(total = 0, size = 6).moved(+1)
        assertEquals(0, v.focus)
        assertEquals(true, v.visible.isEmpty())
    }
}
