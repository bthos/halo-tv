package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertEquals

/** A list comes back in the order it was left in, whatever the launch did to the ranking (AC-11). */
class KeptOrderTest {
    private fun keep(fresh: List<String>, order: List<String>?) = keepOrder(fresh, order) { it }

    @Test
    fun aRankingChangeDoesNotReorder() {
        assertEquals(listOf("a", "b", "c"), keep(fresh = listOf("c", "a", "b"), order = listOf("a", "b", "c")))
        assertEquals(listOf("c", "a", "b"), keep(fresh = listOf("c", "a", "b"), order = null), "a fresh open takes the new order")
    }

    @Test
    fun newItemsGoLastAndRemovedOnesDropOut() {
        assertEquals(
            listOf("a", "c", "new2", "new1"),
            keep(fresh = listOf("new2", "c", "new1", "a"), order = listOf("a", "b", "c")),
        )
    }
}
