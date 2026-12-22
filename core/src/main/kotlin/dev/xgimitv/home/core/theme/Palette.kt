package dev.xgimitv.home.core.theme

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Every colour Home draws, as opaque `0xAARRGGBB`; [wedge] are the nine calibration squares, darkest step first. */
data class ThemeColors(
    val wall: Int,
    val surface1: Int,
    val surface2: Int,
    val surface3: Int,
    val fg1: Int,
    val fg2: Int,
    val accent: Int,
    val onAccent: Int,
    val accentSurface: Int,
    val ring: Int,
    val ok: Int,
    val warn: Int,
    val dangerSurface: Int,
    val onDangerSurface: Int,
    val wedge: List<Int>,
)

/**
 * The colour half of `design-system/tokens/colors.css` (D-A20): lightness comes from [ThemeEngine], chroma, accent and
 * semantic hues are the CSS values. The CSS is written in OKLCH, so the conversion to sRGB happens here.
 */
object Palette {
    private const val WEDGE_STEP = 0.012

    private class Chroma(
        val wall: Double = 0.014,
        val dimL: Double = 0.78,
        val accentL: Double = 0.80,
        val accentC: Double = 0.15,
        val semL: Double = 0.80,
        val semSurfaceL: Double = 0.30,
    )

    private fun chroma(theme: Theme): Chroma = when (theme) {
        Theme.EMBER -> Chroma()
        Theme.MOON -> Chroma(wall = 0.022, accentC = 0.12)
        Theme.GRAPHITE -> Chroma(wall = 0.004, accentC = 0.045, accentL = 0.84)
        Theme.MOSS -> Chroma(wall = 0.02, accentC = 0.12, accentL = 0.78)
        Theme.DAYLIGHT -> Chroma(wall = 0.016, dimL = 0.42, accentL = 0.52, semL = 0.46, semSurfaceL = 0.92)
    }

    fun of(theme: Theme, floor: Int): ThemeColors {
        val t = ThemeEngine.tokens(theme, floor)
        val c = chroma(theme)
        val hue = theme.hue.toDouble()
        val light = theme.dir < 0
        return ThemeColors(
            wall = argb(t.wallL, c.wall, hue),
            surface1 = argb(t.surfaceL[0], c.wall, hue),
            surface2 = argb(t.surfaceL[1], c.wall, hue),
            surface3 = argb(t.surfaceL[2], c.wall, hue),
            fg1 = argb(t.inkL, 0.012, hue),
            fg2 = argb(c.dimL, 0.014, hue),
            accent = argb(c.accentL, c.accentC, hue),
            onAccent = if (light) argb(0.98, 0.01, hue) else argb(1 - t.inkL + 0.04, 0.04, hue),
            accentSurface = argb(t.wallL + theme.dir * 0.10, c.accentC * 0.55, hue),
            ring = if (light) argb(0.2, 0.03, hue) else argb(t.inkL - 0.02, 0.07, hue),
            ok = argb(c.semL, 0.14, 150.0),
            warn = argb(c.semL, 0.14, 85.0),
            dangerSurface = argb(c.semSurfaceL, 0.08, 25.0),
            onDangerSurface = if (light) argb(0.34, 0.12, 25.0) else argb(0.93, 0.03, 25.0),
            wedge = (1..WallCalibration.SQUARES).map { argb(t.wallL + theme.dir * WEDGE_STEP * it, c.wall, hue) },
        )
    }

    /** OKLCH to opaque sRGB; out-of-gamut channels are clipped. */
    fun argb(l: Double, c: Double, hueDegrees: Double): Int {
        val h = hueDegrees * PI / 180
        val a = c * cos(h)
        val b = c * sin(h)
        val l3 = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val m3 = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val s3 = (l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        val r = channel(4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3)
        val g = channel(-1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3)
        val bl = channel(-0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }

    private fun channel(linear: Double): Int {
        val v = linear.coerceIn(0.0, 1.0)
        val srgb = if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1 / 2.4) - 0.055
        return (srgb * 255).roundToInt()
    }
}
