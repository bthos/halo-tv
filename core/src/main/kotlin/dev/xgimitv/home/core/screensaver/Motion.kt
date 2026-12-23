package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.theme.Theme
import dev.xgimitv.home.core.theme.ThemeEngine
import dev.xgimitv.home.core.theme.Palette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// Drawn motion as pure functions of the time in seconds and a seed. Results go into an argument: no allocation
// in a draw loop.

/** [scale] 1 to 1.15; [x] and [y] are -1 to 1 of the slack the zoom leaves, so no edge ever shows. */
class KenBurnsFrame(var scale: Float = 1f, var x: Float = 0f, var y: Float = 0f)

/** A shift in pixels of the 1920 x 1080 frame. */
class Offset(var x: Float = 0f, var y: Float = 0f)

/** A repeatable value in 0 until 1 for [seed] and [index]. */
private fun hash(seed: Int, index: Int): Double {
    var h = index * 0x27d4eb2d + seed * 0x165667b1 + 0x61c88647
    h = (h xor (h ushr 15)) * 0x2c1b3c6d
    h = (h xor (h ushr 12)) * 0x297a2d39
    h = h xor (h ushr 15)
    return (h ushr 1) / (Int.MAX_VALUE + 1.0)
}

private fun wave(t: Double, periodSec: Double, phase: Double): Double = sin(2 * PI * (t / periodSec + phase))

object KenBurns {
    fun at(t: Double, seed: Int, out: KenBurnsFrame) {
        out.scale = (1.075 + 0.065 * wave(t, 60.0, hash(seed, 0))).toFloat()
        out.x = (0.8 * wave(t, 90.0, hash(seed, 1))).toFloat()
        out.y = (0.6 * wave(t, 72.0, hash(seed, 2))).toFloat()
    }
}

/** The bright spot of the fallback gradient: an ellipse gone round in 150 s, 7 to 10 px/s, never still. */
object FallbackDrift {
    private const val PERIOD_SEC = 150.0

    fun at(t: Double, seed: Int, out: Offset) {
        val angle = 2 * PI * (t / PERIOD_SEC + hash(seed, 3))
        out.x = (230 * cos(angle)).toFloat()
        out.y = (170 * sin(angle)).toFloat()
    }
}

object Starfield {
    /** How much larger than the frame the sky photograph is, on each side. */
    const val SLACK_X = 64f
    const val SLACK_Y = 52f

    /** The two periods a star's brightness follows, and how far each moves it. */
    const val TWINKLE_A_SEC = 5.0
    const val TWINKLE_B_SEC = 7.5
    private const val TWINKLE_DEPTH = 0.08

    fun drift(t: Double, seed: Int, out: Offset) {
        out.x = (60 * wave(t, 240.0, hash(seed, 4))).toFloat()
        out.y = (40 * wave(t, 180.0, hash(seed, 5))).toFloat()
    }

    /** The two phases of star [index], 0 until 1. */
    fun phaseA(index: Int, seed: Int): Double = hash(seed, 2 * index + 16)

    fun phaseB(index: Int, seed: Int): Double = hash(seed, 2 * index + 17)

    /** The brightness of star [index] as a share of the cap: each on its own phase, so the sky as a whole holds. */
    fun twinkle(t: Double, index: Int, seed: Int): Float = (
        1 - 2 * TWINKLE_DEPTH +
            TWINKLE_DEPTH * wave(t, TWINKLE_A_SEC, phaseA(index, seed)) +
            TWINKLE_DEPTH * wave(t, TWINKLE_B_SEC, phaseB(index, seed))
        ).toFloat()

    /** The encoded grey one floor step above black: what is dimmer would grey the wall without showing as a star. */
    fun blackBelow(theme: Theme, floor: Int): Int = Palette.argb(ThemeEngine.tokens(theme, floor).surfaceL[0], 0.0, 0.0) and 0xFF

    /** [channel] under [cap]; below [floor] it goes to black. */
    fun level(channel: Int, cap: Float, floor: Int): Int {
        val capped = (channel * cap).roundToInt()
        return if (capped < floor) 0 else capped
    }
}
