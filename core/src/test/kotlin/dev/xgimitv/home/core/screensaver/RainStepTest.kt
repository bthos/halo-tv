package dev.xgimitv.home.core.screensaver

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** AC-27, tech-plan B9: water is moved, never made or lost; only weight sets a drop off, and keeps it going. */
class RainStepTest {
    private object Glass : RainCanvas {
        override fun mist(x: Float, y: Float, r: Float) = Unit
        override fun wipe(x: Float, y: Float, hx: Float, hy: Float) = Unit
        override fun erase(x: Float, y: Float, r: Float, clear: Boolean) = Unit
        override fun drop(
            x: Float, y: Float, r: Float, stretch: Float, a2: Float, p2: Float, a3: Float, p3: Float, shadow: Float,
        ) = Unit
    }

    /** Two minutes of rain on a wet pane. */
    private fun rained(seed: Int) = RainStep(seed).also { rain ->
        rain.settle(Glass)
        repeat(30 * 120) { rain.step(Glass) }
    }

    @Test
    fun allTheWaterThatRainedIsAccountedFor() {
        val rain = rained(1)
        val held = rain.sittingVolume() + rain.runningVolume()
        val gone = rain.filmed + rain.evaporated + rain.runOff + rain.spilled
        assertTrue(rain.filmed > 0 && rain.evaporated > 0 && rain.runOff > 0, "every way out is taken")
        assertEquals(rain.rained, held + gone, rain.rained * 1e-5)
    }

    @Test
    fun aDropSetsOffOnlyOnceAMergeTakesItPastCritical() {
        val rain = RainStep(1)
        val critical = RainStep.critical(500f, 500f)
        rain.rest(Glass, 500f, 500f, critical * 0.9f)
        assertEquals(0, rain.starts)
        rain.rest(Glass, 505f, 500f, critical * 0.7f)
        assertEquals(1, rain.starts)
    }

    @Test
    fun noDropSetsOffBelowTheCriticalSize() {
        for (seed in 1..3) {
            val rain = rained(seed)
            assertTrue(rain.starts > 0, "seed $seed")
            assertTrue(rain.leastStart >= 1f, "seed $seed: ${rain.leastStart}")
        }
    }

    @Test
    fun aRunnerNeitherHaltsNorStandsAboveTheSustainingSize() {
        for (seed in 1..3) {
            val rain = RainStep(seed)
            rain.settle(Glass)
            val y = FloatArray(rain.runners.size)
            val ran = BooleanArray(rain.runners.size)
            repeat(30 * 120) {
                val starts = rain.starts
                rain.step(Glass)
                rain.runners.forEachIndexed { i, d ->
                    // A place taken again in this step holds another drop.
                    if (ran[i] && d.on && rain.starts == starts) assertTrue(d.y > y[i], "seed $seed: stood at r ${d.r}")
                    ran[i] = d.on && d.r >= RainStep.STOP
                    y[i] = d.y
                }
            }
            assertTrue(rain.halts > 0, "seed $seed")
            assertTrue(rain.largestHalt < RainStep.STOP, "seed $seed: ${rain.largestHalt}")
        }
    }
}
