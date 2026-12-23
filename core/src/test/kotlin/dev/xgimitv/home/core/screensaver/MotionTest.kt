package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.theme.Theme
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** AC-12 Ken Burns, AC-8 drawn motion, AC-9c no flashes, AC-11 the star floor. All are pure functions of time and seed. */
class MotionTest {
    private val frame = 1.0 / 30

    private fun burns(t: Double, seed: Int = 7) = KenBurnsFrame().also { KenBurns.at(t, seed, it) }

    private fun distance(a: KenBurnsFrame, b: KenBurnsFrame) =
        abs(a.scale - b.scale) + abs(a.x - b.x) + abs(a.y - b.y)

    @Test
    fun theZoomStaysWithinBoundsAndNeverShowsAnEdge() {
        var t = 0.0
        var widest = 1f
        while (t < 300) {
            val f = burns(t)
            assertTrue(f.scale in 1f..1.15f, "scale ${f.scale} at $t")
            assertTrue(f.x in -1f..1f && f.y in -1f..1f, "pan outside the slack at $t")
            widest = maxOf(widest, f.scale)
            t += 0.5
        }
        assertTrue(widest > 1.05f, "the picture never moves in")
    }

    @Test
    fun aPanCycleTakesAtLeastFortySecondsAndMovesSmoothly() {
        for (period in 1..39) {
            assertTrue((0..80).any { distance(burns(it.toDouble()), burns((it + period).toDouble())) > 0.02 }, "repeats after $period s")
        }
        var previous = burns(0.0)
        var t = frame
        while (t < 120) {
            val f = burns(t)
            assertTrue(distance(previous, f) < 0.02, "a jump at $t")
            previous = f
            t += frame
        }
    }

    @Test
    fun theFallbackGradientDriftsSlowlyAndNeverStops() {
        fun at(t: Double) = Offset().also { FallbackDrift.at(t, 3, it) }
        var t = 0.0
        while (t < 400) {
            val a = at(t)
            val b = at(t + 0.1)
            val speed = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) / 0.1
            assertTrue(speed in 5.9..10.1, "speed $speed px/s at $t")
            t += 1.0
        }
    }

    @Test
    fun theSkyDriftsWithinThePhotographsSlack() {
        fun at(t: Double) = Offset().also { Starfield.drift(t, 11, it) }
        var moved = 0f
        var t = 0.0
        while (t < 3600) {
            val a = at(t)
            val b = at(t + 1)
            assertTrue(abs(a.x) <= 64f && abs(a.y) <= 52f, "outside the 2048x1184 photograph at $t")
            assertTrue(hypot(b.x - a.x, b.y - a.y) <= 10f, "faster than 10 px/s at $t")
            moved = maxOf(moved, hypot(a.x - at(0.0).x, a.y - at(0.0).y))
            t += 7.0
        }
        assertTrue(moved > 20f)
    }

    @Test
    fun starsTwinkleWithoutChangingTheBrightnessOfTheSky() {
        fun mean(t: Double) = (0 until 2000).sumOf { Starfield.twinkle(t, it, 5).toDouble() } / 2000
        var previous = mean(0.0)
        var t = frame
        while (t < 10) {
            val now = mean(t)
            assertTrue(abs(now - previous) / previous <= 0.03, "the sky flashes at $t")
            previous = now
            t += frame
        }
        val one = (0..100).map { Starfield.twinkle(it * 0.1, 42, 5) }
        assertTrue(one.max() - one.min() > 0.05f, "a star does not twinkle")
        assertTrue((0 until 2000).all { Starfield.twinkle(1.0, it, 5) in 0f..1f }, "a star above the cap")
        assertTrue((0 until 20).any { Starfield.twinkle(1.0, it, 5) != Starfield.twinkle(1.0, it, 6) })
    }

    @Test
    fun whatIsNotAFloorStepAboveTheWallGoesToBlack() {
        val low = Starfield.blackBelow(Theme.EMBER, 1)
        val high = Starfield.blackBelow(Theme.EMBER, 5)
        assertTrue(low in 1 until high, "a washed wall needs a higher floor: $low, $high")
        assertTrue(high < 64, "floor 5 must leave stars visible under the night cap: $high")

        assertEquals(64, Starfield.level(255, 0.25f, high))
        assertEquals(0, Starfield.level((high - 1) * 4, 0.25f, high))
        assertEquals(high + 1, Starfield.level((high + 1) * 4, 0.25f, high))
    }
}
