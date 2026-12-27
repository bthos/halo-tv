package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertEquals

/** The dock the owner builds by opening apps: first-opened order, no holes. */
class GrowingDockTest {
    private val available = (1..8).map { "p$it" }.toSet()
    private fun grow(vararg pkgs: String, from: List<String> = emptyList()) =
        pkgs.fold(from) { dock, pkg -> GrowingDock.add(dock, pkg, available) }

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
    fun anUninstalledOrHiddenAppTakesNoPlace() {
        val dock = listOf("p1", "gone", "p2", "p3", "p4", "p5")
        assertEquals(listOf("p1", "p2", "p3", "p4", "p5", "p6"), grow("p6", from = dock))
    }

    @Test
    fun aHiddenOrUnknownAppIsNotAdded() {
        assertEquals(emptyList(), grow("hidden.app"))
    }
}
