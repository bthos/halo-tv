package dev.xgimitv.home.core.screensaver

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// «Дождь» (AC-27): how the water moves, ported from the accepted mockup (`rain.html`) in its order of draws. All
// coordinates are pixels of the 1920 x 1080 glass, y down. No allocation after construction.

/** What [RainStep] paints with, in the order it asks. */
interface RainCanvas {
    /** A soft round patch of condensation of radius [r], into the glass. */
    fun mist(x: Float, y: Float, r: Float)

    /** A patch of the glass wiped clear by a running drop, half sizes [hx], [hy]. */
    fun wipe(x: Float, y: Float, hx: Float, hy: Float)

    /**
     * One drop of radius [r]: into the glass when [RainStep] rests it there, onto the screen from
     * [RainStep.running]. [stretch] draws it out upwards; [a2] to [p3] bend its outline.
     */
    fun drop(x: Float, y: Float, r: Float, stretch: Float, a2: Float, p2: Float, a3: Float, p3: Float)
}

/** The rain of one run: the same [seed] gives the same drops. */
class RainStep(private var seed: Int) {
    private class Runner {
        var on = false
        var r = 0f
        var x = 0f
        var y = 0f
        var v = 0f
        var to = 0f
        var vx = 0f
        var wait = 0f
        var trail = 0f
        var a2 = 0f
        var p2 = 0f
        var a3 = 0f
        var p3 = 0f
    }

    private val runners = Array(RUNNERS) { Runner() }
    private var owedRunner = 0f
    private var owedBead = 0f

    /** The water already on a fogged pane when the scene opens; [WARM_UP_STEPS] calls of [step] follow. */
    fun settle(canvas: RainCanvas) {
        spray(canvas, FIRST_SPRAY)
        for (i in 0 until FIRST_BEADS) bead(canvas)
        for (i in 0 until FIRST_RUNNERS) launch(runners[i], anywhere = true)
    }

    /** One thirtieth of a second: what it paints stays on the glass. */
    fun step(canvas: RainCanvas) {
        mist(canvas)
        spray(canvas, SPRAY_PER_STEP)
        owedBead += STEP_SEC * BEADS_PER_SEC
        if (owedBead >= 1) {
            owedBead -= 1
            bead(canvas)
        }
        owedRunner -= STEP_SEC
        var live = 0
        var free: Runner? = null
        for (d in runners) if (d.on) live++ else if (free == null) free = d
        if (free != null && live < WANTED_RUNNERS && owedRunner <= 0) {
            launch(free, anywhere = false)
            owedRunner = between(0.2f, 1.4f)
        }
        for (d in runners) if (d.on) move(canvas, d)
    }

    /** The running drops of this frame, which lie over the glass and leave nothing on it. */
    fun running(canvas: RainCanvas) {
        for (d in runners) {
            if (d.on) canvas.drop(d.x, d.y, d.r, 1.08f + min(d.v / 110, 0.75f), d.a2, d.p2, d.a3, d.p3)
        }
    }

    /** mulberry32, cut to the 24 bits a Float holds: 0 until 1. */
    private fun rnd(): Float {
        seed += 0x6D2B79F5
        var t = seed
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        return ((t xor (t ushr 14)) ushr 8) / 16_777_216f
    }

    private fun between(a: Float, b: Float): Float = a + (b - a) * rnd()

    /** A drop that stays. */
    private fun rest(canvas: RainCanvas, x: Float, y: Float, r: Float) {
        canvas.drop(x, y, r, 1 + rnd() * 0.12f, between(-0.09f, 0.09f), between(0f, TURN), between(-0.05f, 0.05f), between(0f, TURN))
    }

    /** Fine spray: mostly tiny, sometimes a hit of a few millimetres. */
    private fun spray(canvas: RainCanvas, n: Int) {
        for (i in 0 until n) {
            val k = rnd()
            val r = if (k < 0.80f) between(1.8f, 4f) else if (k < 0.975f) between(4f, 8f) else between(8f, 16f)
            rest(canvas, between(0f, W), between(0f, H), r)
        }
    }

    /** A larger sitting drop, often with satellites. */
    private fun bead(canvas: RainCanvas) {
        val x = between(0f, W)
        val y = between(0f, H)
        val r = 12 + 26 * rnd().pow(2.2f)
        rest(canvas, x, y, r)
        var satellites = (rnd() * 5).toInt()
        while (satellites-- > 0) {
            val a = between(0f, TURN)
            val d = r * between(1.25f, 2.2f)
            rest(canvas, x + cos(a) * d, y + sin(a) * d, r * between(0.12f, 0.3f))
        }
    }

    /** Mist returns in soft patches: it closes the trails and takes old spray with it. */
    private fun mist(canvas: RainCanvas) {
        val r = between(60f, 150f)
        canvas.mist(between(0f, W), between(0f, H), r)
    }

    private fun launch(d: Runner, anywhere: Boolean) {
        d.on = true
        d.r = between(12f, 24f) + if (rnd() < 0.18f) between(6f, 18f) else 0f
        d.x = between(30f, W - 30)
        d.y = if (anywhere) between(-40f, H * 0.7f) else between(-60f, H * 0.35f)
        d.v = 0f
        d.to = 0f
        d.vx = 0f
        d.wait = between(0.2f, 3f)
        d.trail = 0f
        d.a2 = between(-0.07f, 0.07f)
        d.p2 = between(0f, TURN)
        d.a3 = between(-0.05f, 0.05f)
        d.p3 = between(0f, TURN)
    }

    private fun move(canvas: RainCanvas, d: Runner) {
        d.wait -= STEP_SEC
        if (d.wait <= 0) { // stick - slip
            if (d.to == 0f) {
                d.to = between(45f, 130f) * (d.r / 20)
                d.wait = between(0.25f, 1.1f)
                d.vx = between(-0.22f, 0.22f)
            } else {
                d.to = 0f
                d.wait = between(0.4f, 3.2f)
            }
        }
        d.v += (d.to - d.v) * if (d.to > d.v) 0.22f else 0.12f
        if (d.v < 0.5f) return
        val dy = d.v * STEP_SEC
        d.vx += between(-0.09f, 0.09f)
        d.vx *= 0.92f
        val dx = d.vx * dy
        // wipe the path clear, in steps short enough to leave no scallops
        val w = d.r * 0.82f
        val n = max(1, ceil(dy / (w * 0.3f)).roundToInt())
        for (i in 1..n) canvas.wipe(d.x + dx * i / n, d.y + dy * i / n, w * (0.92f + rnd() * 0.16f), w)
        d.x += dx
        d.y += dy
        d.trail -= dy
        if (d.trail < 0) { // water left behind breaks into beads
            d.trail = between(10f, 46f)
            rest(canvas, d.x + between(-0.35f, 0.35f) * d.r, d.y - d.r * between(1.1f, 1.6f), d.r * between(0.12f, 0.34f))
            if (rnd() < 0.2f) d.r *= 0.96f
        }
        if (d.y - d.r * 2 > H || d.r < 9) d.on = false
    }

    companion object {
        const val W = 1920f
        const val H = 1080f
        const val STEP_SEC = 1f / 30

        /** The rain has been going for 25 s when the scene opens. */
        const val WARM_UP_STEPS = 30 * 25

        private const val TURN = 6.3f
        private const val RUNNERS = 22
        private const val WANTED_RUNNERS = 9
        private const val FIRST_RUNNERS = 6
        private const val FIRST_SPRAY = 3200
        private const val FIRST_BEADS = 70
        private const val SPRAY_PER_STEP = 6
        private const val BEADS_PER_SEC = 2.2f
    }
}
