package dev.xgimitv.home.core.screensaver

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// «Дождь» (AC-27): the water on the glass, ported from the accepted mockup (`rain.html`, «water») in its order of
// draws. All coordinates are pixels of the 1920 x 1080 glass, y down. A drop's volume is r^3; it is only moved about,
// and every loss is counted. No allocation after construction.

/** What [RainStep] paints with, in the order it asks. */
interface RainCanvas {
    /** A soft round patch of condensation of radius [r], into the glass. */
    fun mist(x: Float, y: Float, r: Float)

    /** A patch of the glass wiped clear by a running drop, half sizes [hx], [hy]. */
    fun wipe(x: Float, y: Float, hx: Float, hy: Float)

    /** Takes a sitting drop off the glass with a soft disc of half size [r]: to [clear] glass, else to condensation. */
    fun erase(x: Float, y: Float, r: Float, clear: Boolean)

    /**
     * One drop of radius [r]: into the glass when [RainStep] rests it there, onto the screen from
     * [RainStep.running]. [stretch] draws it out upwards; [a2] to [p3] bend its outline; [shadow] weakens the contact
     * shadow of a drop painted again over itself.
     */
    fun drop(x: Float, y: Float, r: Float, stretch: Float, a2: Float, p2: Float, a3: Float, p3: Float, shadow: Float)
}

/** The rain of one run: the same [seed] gives the same drops. */
class RainStep(private var seed: Int) {
    internal class Runner {
        var on = false
        var x = 0f
        var y = 0f
        var r = 0f
        var v = 0f
        var pace = 1f
        var vx = 0f
        var wait = 0f
        var trail = 0f
        var a2 = 0f
        var p2 = 0f
        var a3 = 0f
        var p3 = 0f
    }

    internal val runners = Array(RUNNERS) { Runner() }

    // Sitting drops: parallel arrays, a stack of free places and one linked list per grid cell. Radius 0 is free.
    private val xs = FloatArray(CAP)
    private val ys = FloatArray(CAP)
    private val rs = FloatArray(CAP)
    private val stretches = FloatArray(CAP)
    private val a2s = FloatArray(CAP)
    private val p2s = FloatArray(CAP)
    private val a3s = FloatArray(CAP)
    private val p3s = FloatArray(CAP)
    private val ages = ByteArray(CAP)
    private val cells = IntArray(CAP)
    private val nexts = IntArray(CAP)
    private val prevs = IntArray(CAP)
    private val heads = IntArray(COLS * ROWS) { -1 }
    private val spare = IntArray(CAP) { CAP - 1 - it }
    private var spares = CAP
    private var owedBead = 0f

    // Where the water went: sitting + running + these four is all that rained.
    internal var rained = 0.0
        private set
    internal var filmed = 0.0
        private set
    internal var evaporated = 0.0
        private set
    internal var runOff = 0.0
        private set
    internal var spilled = 0.0
        private set

    internal var starts = 0
        private set
    internal var halts = 0
        private set

    /** The least a drop has set off at, as a share of the critical radius of its place. */
    internal var leastStart = Float.MAX_VALUE
        private set

    /** The largest radius a runner has halted at. */
    internal var largestHalt = 0f
        private set

    internal fun sittingVolume(): Double {
        var v = 0.0
        for (r in rs) v += volume(r)
        return v
    }

    internal fun runningVolume(): Double {
        var v = 0.0
        for (d in runners) if (d.on) v += volume(d.r)
        return v
    }

    /**
     * The water already on a fogged pane when the scene opens, merged unseen and then painted once; [WARM_UP_STEPS]
     * calls of [step] follow.
     */
    fun settle(canvas: RainCanvas) {
        spray(Unseen, FIRST_SPRAY)
        for (i in 0 until FIRST_BEADS) bead(Unseen)
        for (i in 0 until CAP) if (rs[i] > 0) paint(canvas, i, 1f)
    }

    /** One thirtieth of a second: what it paints stays on the glass. */
    fun step(canvas: RainCanvas) {
        condense(canvas)
        spray(canvas, SPRAY_PER_STEP)
        owedBead += STEP_SEC * BEADS_PER_SEC
        if (owedBead >= 1) {
            owedBead -= 1
            bead(canvas)
        }
        for (d in runners) if (d.on) run(canvas, d)
        join()
    }

    /** The running drops of this frame, which lie over the glass and leave nothing on it. */
    fun running(canvas: RainCanvas) {
        for (d in runners) {
            if (d.on) canvas.drop(d.x, d.y, d.r, 1.08f + min(d.v / 110, 0.75f), d.a2, d.p2, d.a3, d.p3, 1f)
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

    /** Fine spray: mostly tiny, sometimes a hit of a few millimetres. */
    private fun spray(canvas: RainCanvas, n: Int) {
        for (i in 0 until n) {
            val k = rnd()
            val r = if (k < 0.80f) between(1.8f, 4f) else if (k < 0.975f) between(4f, 8f) else between(8f, 16f)
            hit(canvas, between(0f, W), between(0f, H), r)
        }
    }

    /** A larger drop, often with satellites. */
    private fun bead(canvas: RainCanvas) {
        val x = between(0f, W)
        val y = between(0f, H)
        val r = 12 + 26 * rnd().pow(2.2f)
        fat(canvas, x, y, r)
        var satellites = (rnd() * 5).toInt()
        while (satellites-- > 0) {
            val a = between(0f, TURN)
            val d = r * between(1.25f, 2.2f)
            fat(canvas, x + cos(a) * d, y + sin(a) * d, r * between(0.12f, 0.3f))
        }
    }

    /** Rain never lands already too heavy to hold: a fat drop sits first and sets off only when fed. */
    private fun fat(canvas: RainCanvas, x: Float, y: Float, r: Float) {
        hit(canvas, x, y, if (r > 12) 12 + (r - 12) * 0.3f else r)
    }

    /** Water from the air: onto a runner if it hits one, else onto the glass. */
    private fun hit(canvas: RainCanvas, x: Float, y: Float, r: Float) {
        rained += volume(r)
        for (d in runners) {
            if (!d.on) continue
            val dx = d.x - x
            val dy = d.y - y
            val near = (d.r + r) * TOUCH
            if (dx * dx + dy * dy < near * near) {
                d.r = radius(volume(d.r) + volume(r))
                return
            }
        }
        rest(canvas, x, y, r)
    }

    /** Water comes to rest at [x], [y]: it swallows all it touches, and the gain may take it past critical. */
    internal fun rest(canvas: RainCanvas, x: Float, y: Float, r: Float) {
        var cx = x
        var cy = y
        var cr = r
        var v = volume(r)
        var big = -1
        var bigR = 0f
        var stretch = 0f
        var a2 = 0f
        var p2 = 0f
        var a3 = 0f
        var p3 = 0f
        var parts = 0
        while (parts < MAX_PARTS) {
            val j = touching(cx, cy, cr)
            if (j < 0) break
            val rj = rs[j]
            val vj = volume(rj)
            cx = ((cx * v + xs[j] * vj) / (v + vj)).toFloat()
            cy = ((cy * v + ys[j] * vj) / (v + vj)).toFloat()
            v += vj
            cr = radius(v)
            if (rj > bigR) { // the outline is the biggest parent's
                big = j
                bigR = rj
                stretch = stretches[j]
                a2 = a2s[j]
                p2 = p2s[j]
                a3 = a3s[j]
                p3 = p3s[j]
            }
            // a drop that barely grows stays where it is painted
            if (j == big && cr - rj < 0.25f && parts == 0) {
                rs[j] = cr
                ages[j] = 0
                if (cr >= critical(xs[j], ys[j])) start(canvas, j)
                return
            }
            lift(j)
            if (rj >= 4) erase(canvas, xs[j], ys[j], rj, clear = false)
            parts++
        }
        if (cr > REACH) {
            spilled += volume(cr) - volume(REACH)
            cr = REACH
        }
        if (big < 0) {
            stretch = 1 + rnd() * 0.12f
            a2 = between(-0.09f, 0.09f)
            p2 = between(0f, TURN)
            a3 = between(-0.05f, 0.05f)
            p3 = between(0f, TURN)
        }
        if (spares == 0) {
            spilled += volume(cr)
            return
        }
        val i = spare[--spares]
        xs[i] = cx
        ys[i] = cy
        rs[i] = cr
        stretches[i] = stretch
        a2s[i] = a2
        p2s[i] = p2
        a3s[i] = a3
        p3s[i] = p3
        ages[i] = 0
        val cell = row(cy) * COLS + col(cx)
        val head = heads[cell]
        cells[i] = cell
        prevs[i] = -1
        nexts[i] = head
        if (head >= 0) prevs[head] = i
        heads[cell] = i
        paint(canvas, i, 1f)
        if (cr >= critical(cx, cy)) start(canvas, i)
    }

    private fun lift(i: Int) {
        val prev = prevs[i]
        val next = nexts[i]
        if (prev >= 0) nexts[prev] = next else heads[cells[i]] = next
        if (next >= 0) prevs[next] = prev
        rs[i] = 0f
        spare[spares++] = i
    }

    private fun paint(canvas: RainCanvas, i: Int, shadow: Float) {
        canvas.drop(xs[i], ys[i], rs[i], stretches[i], a2s[i], p2s[i], a3s[i], p3s[i], shadow)
    }

    /** Erases a drop already lifted, then paints again what the patch bit into. */
    private fun erase(canvas: RainCanvas, x: Float, y: Float, r: Float, clear: Boolean) {
        val e = r * 1.4f
        canvas.erase(x, y, e, clear)
        val far = e + REACH
        for (cy in row(y - far)..row(y + far)) {
            for (cx in col(x - far)..col(x + far)) {
                var j = heads[cy * COLS + cx]
                while (j >= 0) {
                    if (rs[j] >= 4) {
                        val dx = xs[j] - x
                        val dy = ys[j] - y
                        val near = e * 0.9f + rs[j]
                        if (dx * dx + dy * dy < near * near) paint(canvas, j, 0.5f)
                    }
                    j = nexts[j]
                }
            }
        }
    }

    /** The first sitting drop that a drop of radius [r] at [x], [y] touches, or -1. */
    private fun touching(x: Float, y: Float, r: Float): Int {
        val far = (r + REACH) * TOUCH
        for (cy in row(y - far)..row(y + far)) {
            for (cx in col(x - far)..col(x + far)) {
                var j = heads[cy * COLS + cx]
                while (j >= 0) {
                    val dx = xs[j] - x
                    val dy = ys[j] - y
                    val near = (r + rs[j]) * TOUCH
                    if (dx * dx + dy * dy < near * near) return j
                    j = nexts[j]
                }
            }
        }
        return -1
    }

    /** Sets sitting drop [i] running, if a runner is free; else it stays. */
    private fun start(canvas: RainCanvas, i: Int) {
        for (d in runners) {
            if (d.on) continue
            d.on = true
            d.x = xs[i]
            d.y = ys[i]
            d.r = rs[i]
            d.a2 = a2s[i]
            d.p2 = p2s[i]
            d.a3 = a3s[i]
            d.p3 = p3s[i]
            d.v = 0f
            d.pace = 1f
            d.vx = 0f
            d.trail = d.r
            d.wait = between(0.2f, 0.5f)
            starts++
            leastStart = min(leastStart, d.r / critical(d.x, d.y))
            lift(i)
            erase(canvas, d.x, d.y, d.r, clear = true)
            return
        }
    }

    /** A runner drinks the sitting drops ahead of it; their mass slows it. */
    private fun drink(canvas: RainCanvas, d: Runner) {
        val far = (d.r + REACH) * DRINK
        for (cy in row(d.y - far)..row(d.y + far)) {
            for (cx in col(d.x - far)..col(d.x + far)) {
                var j = heads[cy * COLS + cx]
                while (j >= 0) {
                    val next = nexts[j]
                    val dx = xs[j] - d.x
                    val dy = ys[j] - d.y
                    val rj = rs[j]
                    val near = (d.r + rj) * DRINK
                    // behind it is its own trail
                    if (dy >= -0.35f * d.r && dx * dx + dy * dy < near * near) {
                        val v = volume(d.r)
                        val vj = volume(rj)
                        d.x += (dx * vj / (v + vj)).toFloat()
                        d.v *= (v / (v + vj)).toFloat()
                        d.r = radius(v + vj)
                        lift(j)
                        if (rj >= 4) erase(canvas, xs[j], ys[j], rj, clear = true)
                    }
                    j = next
                }
            }
        }
    }

    private fun run(canvas: RainCanvas, d: Runner) {
        d.wait -= STEP_SEC
        if (d.wait <= 0) { // stick - slip: the pace jitters, the drop does not stop
            d.pace = between(0.35f, 1.65f)
            d.wait = between(0.12f, 0.6f)
            d.vx = between(-0.22f, 0.22f)
        }
        val to = (40 + 9 * (d.r - STOP)) * d.pace // px/s: heavier runs faster
        d.v += (to - d.v) * if (to > d.v) 0.22f else 0.12f
        val dy = min(d.v * STEP_SEC, d.r)
        d.vx += between(-0.09f, 0.09f)
        d.vx *= 0.92f
        val dx = d.vx * dy
        // wipe the path clear, in steps short enough to leave no scallops
        val w = d.r * 0.82f
        val n = max(1, ceil(dy / (w * 0.3f)).toInt())
        for (i in 1..n) canvas.wipe(d.x + dx * i / n, d.y + dy * i / n, w * (0.92f + rnd() * 0.16f), w)
        d.x += dx
        d.y += dy
        val film = FILM * d.r * d.r * dy
        d.r = radius(volume(d.r) - film)
        filmed += film
        drink(canvas, d)
        d.trail -= dy
        if (d.trail < 0) { // the trail is the runner's own water
            val t = d.r * between(0.2f, 0.38f)
            d.r = radius(volume(d.r) - volume(t))
            d.trail = d.r * between(0.5f, 1.6f) + 4
            rest(canvas, d.x + between(-0.35f, 0.35f) * d.r, d.y - d.r - t - between(1f, 6f), t)
        }
        if (d.y - d.r * 2 > H) {
            d.on = false
            runOff += volume(d.r)
        } else if (d.r < STOP) {
            d.on = false
            halts++
            largestHalt = max(largestHalt, d.r)
            rest(canvas, d.x, d.y, d.r)
        }
    }

    /** Runners that touch become one: volume and momentum add up. */
    private fun join() {
        for (i in 0 until RUNNERS) {
            val a = runners[i]
            if (!a.on) continue
            for (k in i + 1 until RUNNERS) {
                val b = runners[k]
                if (!b.on) continue
                val dx = b.x - a.x
                val dy = b.y - a.y
                val near = (a.r + b.r) * TOUCH
                if (dx * dx + dy * dy >= near * near) continue
                val va = volume(a.r)
                val vb = volume(b.r)
                val v = va + vb
                a.x = ((a.x * va + b.x * vb) / v).toFloat()
                a.y = max(a.y, b.y)
                a.v = ((a.v * va + b.v * vb) / v).toFloat()
                a.vx = ((a.vx * va + b.vx * vb) / v).toFloat()
                a.pace = max(a.pace, b.pace)
                a.r = radius(v)
                b.on = false
            }
        }
    }

    /** Mist returns in soft patches: fine drops fade into it and are gone, big ones are painted again. */
    private fun condense(canvas: RainCanvas) {
        val r = between(60f, 150f)
        val x = between(0f, W)
        val y = between(0f, H)
        canvas.mist(x, y, r)
        val e = r * 0.75f
        for (cy in row(y - e)..row(y + e)) {
            for (cx in col(x - e)..col(x + e)) {
                var j = heads[cy * COLS + cx]
                while (j >= 0) {
                    val next = nexts[j]
                    val dx = xs[j] - x
                    val dy = ys[j] - y
                    val rj = rs[j]
                    if (dx * dx + dy * dy < e * e) {
                        if (rj < GROWN && ++ages[j] >= if (rj < BIG) SMALL_LIFE else BIG_LIFE) {
                            evaporated += volume(rj)
                            lift(j)
                            if (rj >= BIG) erase(canvas, xs[j], ys[j], rj, clear = false)
                        } else if (rj >= BIG) {
                            paint(canvas, j, 0.15f)
                        }
                    }
                    j = next
                }
            }
        }
    }

    /** Painting off, while the first water finds its places. */
    private object Unseen : RainCanvas {
        override fun mist(x: Float, y: Float, r: Float) = Unit
        override fun wipe(x: Float, y: Float, hx: Float, hy: Float) = Unit
        override fun erase(x: Float, y: Float, r: Float, clear: Boolean) = Unit
        override fun drop(
            x: Float, y: Float, r: Float, stretch: Float, a2: Float, p2: Float, a3: Float, p3: Float, shadow: Float,
        ) = Unit
    }

    companion object {
        const val W = 1920f
        const val H = 1080f
        const val STEP_SEC = 1f / 30

        /**
         * 5 s of rain to start the trails. The mockup ran 25 s before its first frame; on the XK03H that held the glass
         * past the 1.5 s of AC-15c.
         */
        const val WARM_UP_STEPS = 30 * 5

        private const val TURN = 6.3f
        private const val FIRST_SPRAY = 3200
        private const val FIRST_BEADS = 70
        private const val SPRAY_PER_STEP = 6
        private const val BEADS_PER_SEC = 2.4f

        /** Drops merge when their centres are closer than (r1 + r2) times this. */
        private const val TOUCH = 0.95f

        /** The same for a runner, about the width it wipes. */
        private const val DRINK = 0.78f

        /** A sitting drop that grows past this sets off; it never does so by itself. */
        private const val CRIT = 22f

        /** A runner halts only when it has shed down to this. */
        internal const val STOP = 14f

        /** Water a runner smears along its track, per pixel of travel and per r^2. */
        private const val FILM = 0.1f

        /** From [BIG] up a drop is painted again after mist; from [GROWN] up it does not evaporate. */
        private const val BIG = 8f
        private const val GROWN = 14f
        private const val SMALL_LIFE = 14
        private const val BIG_LIFE = 45

        /** The largest sitting radius. */
        private const val REACH = 48f
        private const val MAX_PARTS = 8

        private const val CAP = 8000
        private const val RUNNERS = 40
        private const val CELL = 64
        private const val COLS = 30
        private const val ROWS = 17

        private fun col(x: Float): Int = (x.toInt() / CELL).coerceIn(0, COLS - 1)

        private fun row(y: Float): Int = (y.toInt() / CELL).coerceIn(0, ROWS - 1)

        private fun volume(r: Float): Double = r.toDouble() * r * r

        private fun radius(volume: Double): Float = Math.cbrt(volume).toFloat()

        /** The glass is not quite even: the critical radius differs by up to a tenth from place to place. */
        internal fun critical(x: Float, y: Float): Float {
            val n = (((x / 48).toInt() * 73856093) xor ((y / 48).toInt() * 19349663)) * 0x5bd1e995
            return CRIT * (0.9f + (n ushr 24) / 1275f)
        }
    }
}
