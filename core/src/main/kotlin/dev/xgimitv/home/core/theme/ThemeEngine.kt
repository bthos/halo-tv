package dev.xgimitv.home.core.theme

/**
 * Five themes, each a hue and a direction (UX-R10). Numbers mirror `design-system/tokens/colors.css`:
 * [dir] is +1 when surfaces rise from a dark wall toward light, -1 for a lit room where they fall toward dark.
 */
enum class Theme(val hue: Int, val dir: Int, val wallL: Double, val inkL: Double) {
    EMBER(hue = 62, dir = 1, wallL = 0.16, inkL = 0.96),
    MOON(hue = 262, dir = 1, wallL = 0.16, inkL = 0.96),
    GRAPHITE(hue = 255, dir = 1, wallL = 0.16, inkL = 0.96),
    MOSS(hue = 150, dir = 1, wallL = 0.16, inkL = 0.96),
    DAYLIGHT(hue = 70, dir = -1, wallL = 0.95, inkL = 0.22),
}

/** Lightness is OKLCH L in 0..1; weights are font weights. [surfaceL] holds surface-1..3 in order. */
data class ThemeTokens(
    val wallL: Double,
    val surfaceL: List<Double>,
    val inkL: Double,
    val ringWidthPx: Int,
    val bodyWeight: Int,
    val mediumWeight: Int,
    val strongWeight: Int,
    val displayWeight: Int,
)

/**
 * A theme is a function of (hue, floor); the floor is how many wedge steps the user could not tell apart.
 * On a washed wall faint surface steps vanish, so every step grows with the floor, the ring thickens and
 * strokes get heavier instead of using a grade axis.
 */
object ThemeEngine {
    const val STEP_PER_FLOOR = 0.018
    val FLOORS = 1..5

    fun tokens(theme: Theme, floor: Int): ThemeTokens {
        require(floor in FLOORS) { "floor must be in $FLOORS, was $floor" }
        val step = STEP_PER_FLOOR * floor
        val grade = (floor - 1) * 40
        return ThemeTokens(
            wallL = theme.wallL,
            surfaceL = (1..3).map { theme.wallL + theme.dir * step * it },
            inkL = theme.inkL,
            ringWidthPx = 3 + floor,
            bodyWeight = 400 + grade,
            mediumWeight = 500 + grade,
            strongWeight = 650 + (floor - 1) * 20,
            displayWeight = 520 + grade,
        )
    }
}
