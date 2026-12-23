package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertEquals

/** The dock the owner builds by opening apps: a tile never moves once placed (UX-R2). */
class GrowingDockTest {
    private val available = (1..8).map { "p$it" }.toSet()
    private fun grow(vararg pkgs: String, from: List<String?> = emptyList()) =
        pkgs.fold(from) { places, pkg -> GrowingDock.add(places, pkg, available) }

    @Test
    fun eachNewAppTakesTheNextFreePlace() {
        assertEquals(listOf("p3", "p1"), grow("p3", "p1"))
    }

    @Test
    fun anAppAlreadyInTheDockIsNotAddedAgain() {
        assertEquals(listOf("p1", "p2"), grow("p1", "p2", "p1"))
    }

    @Test
    fun aFullDockTakesNothing() {
        val full = grow("p1", "p2", "p3", "p4", "p5", "p6")
        assertEquals(full, grow("p7", from = full))
    }

    @Test
    fun aRemovedTileLeavesAHoleThatTheNextNewAppFills() {
        val holed = GrowingDock.remove(grow("p1", "p2", "p3"), "p2")
        assertEquals(listOf("p1", null, "p3"), holed)
        assertEquals(listOf("p1", "p4", "p3"), grow("p4", from = holed))
    }

    @Test
    fun thePlaceOfAnUninstalledOrHiddenAppIsFree() {
        assertEquals(listOf("p1", "p3"), GrowingDock.add(listOf("gone", "p3"), "p1", available))
    }

    @Test
    fun aHiddenOrUnknownAppIsNotAdded() {
        assertEquals(emptyList(), grow("hidden.app"))
    }
}
