package dev.xgimitv.home.core.theme

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * A theme is a function of (hue, floor); the floor is how many wedge steps the user could not tell apart (UX-R10).
 * On a washed wall faint surface steps vanish, so every step grows with the floor and text and ring must survive the worst case.
 */
class ThemeEngineTest {
    private val floors = 1..5

    @Test
    fun surfaceStepsGrowWithTheFloorAwayFromTheWall() {
        val t = ThemeEngine.tokens(Theme.EMBER, floor = 2)
        assertEquals(0.16, t.wallL, 1e-9)
        assertEquals(listOf(0.196, 0.232, 0.268), t.surfaceL, 1e-9)
    }

    @Test
    fun aLitRoomThemeFallsTowardDarkInsteadOfRising() {
        val t = ThemeEngine.tokens(Theme.DAYLIGHT, floor = 2)
        assertEquals(0.95, t.wallL, 1e-9)
        assertEquals(listOf(0.914, 0.878, 0.842), t.surfaceL, 1e-9)
    }

    @Test
    fun everySurfaceIsAtLeastOneFloorStepFromTheOneBelowItOnEveryThemeAndFloor() {
        for (theme in Theme.entries) for (floor in floors) {
            val t = ThemeEngine.tokens(theme, floor)
            val chain = listOf(t.wallL) + t.surfaceL
            for ((a, b) in chain.zipWithNext()) {
                assertTrue(abs(b - a) >= 0.018 * floor - 1e-9, "$theme floor $floor: gap ${abs(b - a)}")
            }
            assertTrue(chain.all { it in 0.0..1.0 }, "$theme floor $floor stays inside the lightness range")
        }
    }

    @Test
    fun textKeepsItsContrastOnTheHighestSurfaceEvenOnTheWashedWall() {
        for (theme in Theme.entries) for (floor in floors) {
            val t = ThemeEngine.tokens(theme, floor)
            assertTrue(abs(t.inkL - t.surfaceL.last()) >= 0.4, "$theme floor $floor: text vs surface-3")
        }
    }

    @Test
    fun theFocusRingIsAtLeastFourPixelsAndThickensWithTheFloor() {
        val rings = floors.map { ThemeEngine.tokens(Theme.MOON, it).ringWidthPx }
        assertEquals(listOf(4, 5, 6, 7, 8), rings)
    }

    @Test
    fun weightRisesWithTheFloorInsteadOfAGradeAxis() {
        val w = floors.map { ThemeEngine.tokens(Theme.GRAPHITE, it) }
        assertEquals(listOf(400, 440, 480, 520, 560), w.map { it.bodyWeight })
        assertEquals(listOf(500, 540, 580, 620, 660), w.map { it.mediumWeight })
        assertEquals(listOf(650, 670, 690, 710, 730), w.map { it.strongWeight })
        assertEquals(listOf(520, 560, 600, 640, 680), w.map { it.displayWeight })
    }

    @Test
    fun theFiveThemesExistAndOnlyDaylightIsForALitRoom() {
        assertEquals(listOf("EMBER", "MOON", "GRAPHITE", "MOSS", "DAYLIGHT"), Theme.entries.map { it.name })
        assertEquals(listOf(Theme.DAYLIGHT), Theme.entries.filter { it.dir == -1 })
    }

    @Test
    fun aFloorOutsideOneToFiveIsRejected() {
        assertFailsWith<IllegalArgumentException> { ThemeEngine.tokens(Theme.EMBER, 0) }
        assertFailsWith<IllegalArgumentException> { ThemeEngine.tokens(Theme.EMBER, 6) }
    }

    private fun assertEquals(expected: List<Double>, actual: List<Double>, tolerance: Double) {
        assertEquals(expected.size, actual.size)
        for (i in expected.indices) kotlin.test.assertEquals(expected[i], actual[i], tolerance)
    }
}
