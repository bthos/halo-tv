package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.theme.Palette
import kotlin.math.roundToInt

/** The brightness cap: a multiplier of the encoded sRGB value, the same meaning for every layer on the wall. */
object Brightness {
    private const val EVENING_SHARE = 0.6f

    fun cap(part: DayPart, settings: ScreensaverSettings): Float = when (part) {
        DayPart.MORNING, DayPart.DAY -> settings.dayMax / 100f
        DayPart.EVENING -> settings.dayMax * EVENING_SHARE / 100f
        DayPart.NIGHT -> settings.nightMax / 100f
    }

    /** The largest encoded channel value [cap] lets through. */
    fun maxChannel(cap: Float): Int = (255 * cap).roundToInt()

    /** [argb] multiplied by [cap]; alpha is kept. */
    fun dim(argb: Int, cap: Float): Int {
        val r = ((argb shr 16 and 0xFF) * cap).roundToInt()
        val g = ((argb shr 8 and 0xFF) * cap).roundToInt()
        val b = ((argb and 0xFF) * cap).roundToInt()
        return (argb and (0xFF shl 24)) or (r shl 16) or (g shl 8) or b
    }
}

/** The drawn colours of a day part before the cap: the fallback gradient runs from [top], its bright spot, to [bottom]. */
data class Look(val top: Int, val bottom: Int, val cap: Float)

object Looks {
    private val MORNING = Palette.argb(0.55, 0.07, 80.0) to Palette.argb(0.28, 0.04, 70.0)
    private val DAY = Palette.argb(0.50, 0.04, 92.0) to Palette.argb(0.25, 0.02, 90.0)
    private val EVENING = Palette.argb(0.42, 0.09, 50.0) to Palette.argb(0.14, 0.03, 45.0)
    private val NIGHT = Palette.argb(0.32, 0.04, 260.0) to Palette.argb(0.08, 0.01, 260.0)

    fun of(part: DayPart, settings: ScreensaverSettings): Look {
        val (top, bottom) = when (part) {
            DayPart.MORNING -> MORNING
            DayPart.DAY -> DAY
            DayPart.EVENING -> EVENING
            DayPart.NIGHT -> NIGHT
        }
        return Look(top, bottom, Brightness.cap(part, settings))
    }

    /** The cross-fade over a day-part boundary, [elapsedMs] after it. */
    fun transition(from: Look, to: Look, elapsedMs: Long): Look {
        val t = Fades.progress(elapsedMs, Fades.DAYPART_MS)
        return when (t) {
            0f -> from
            1f -> to
            else -> Look(mix(from.top, to.top, t), mix(from.bottom, to.bottom, t), from.cap + (to.cap - from.cap) * t)
        }
    }

    private fun mix(from: Int, to: Int, t: Float): Int {
        fun channel(shift: Int): Int {
            val a = from shr shift and 0xFF
            val b = to shr shift and 0xFF
            return (a + (b - a) * t).roundToInt() shl shift
        }
        return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
    }
}

/** How long things take to appear: nothing on the wall changes brightness at once. */
object Fades {
    const val START_MS = 2_000L
    const val SCENE_MS = 1_500L
    const val DAYPART_MS = 30_000L

    /** 0 to 1 over [durationMs]. */
    fun progress(elapsedMs: Long, durationMs: Long): Float = (elapsedMs.toFloat() / durationMs).coerceIn(0f, 1f)
}
