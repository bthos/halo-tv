package dev.xgimitv.home.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.AssetManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.core.theme.Palette
import dev.xgimitv.home.core.theme.Theme
import dev.xgimitv.home.core.theme.ThemeColors
import dev.xgimitv.home.core.theme.ThemeEngine
import dev.xgimitv.home.core.theme.ThemeTokens
import kotlin.math.min
import kotlin.math.roundToInt

enum class Weight { BODY, MEDIUM, STRONG, DISPLAY }

/** Inter and Unbounded from the design system, at the variable weight the wall floor asks for. */
class Fonts(private val assets: AssetManager) {
    private val cache = HashMap<Int, Typeface>()

    fun get(display: Boolean, weight: Int, size: Int): Typeface {
        val optical = if (display) 0 else size.coerceIn(14, 32)
        return cache.getOrPut((if (display) 1_000_000 else 0) + weight * 100 + optical) {
            val file = if (display) "Unbounded-Variable.ttf" else "Inter-Variable.ttf"
            val axes = if (display) "'wght' $weight" else "'wght' $weight, 'opsz' $optical"
            Typeface.Builder(assets, file).setFontVariationSettings(axes).build()
        }
    }
}

/**
 * Builders for one theme at one wall floor. All sizes are design pixels of the 1920 x 1080 frame the mockups use,
 * scaled to the panel, so 720p and 4K keep the same proportions.
 */
class Ui(val context: Context, private val fonts: Fonts, theme: Theme, floor: Int) {
    val colors: ThemeColors = Palette.of(theme, floor)
    val tokens: ThemeTokens = ThemeEngine.tokens(theme, floor)

    /** False when the system animator scale is 0: no scaling on focus, cards cut in and out, no draining bars. */
    val animate: Boolean = ValueAnimator.areAnimatorsEnabled()

    /** The focus halo and the wordmark's glow exist only on a dark wall. */
    val halo: Boolean = theme.dir > 0

    private val unit = context.resources.displayMetrics.let { min(it.widthPixels / 1920f, it.heightPixels / 1080f) }

    fun px(value: Int): Int = (value * unit).roundToInt()

    fun text(
        value: CharSequence,
        size: Int,
        color: Int = colors.fg1,
        weight: Weight = Weight.MEDIUM,
        lines: Int = 1,
        lineHeight: Float = 1.35f,
    ): TextView = TextView(context).apply {
        val display = weight == Weight.DISPLAY
        typeface = fonts.get(
            display,
            when (weight) {
                Weight.BODY -> tokens.bodyWeight
                Weight.MEDIUM -> tokens.mediumWeight
                Weight.STRONG -> tokens.strongWeight
                Weight.DISPLAY -> tokens.displayWeight
            },
            size,
        )
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
        setTextColor(color)
        includeFontPadding = false
        setLineHeight(px((size * lineHeight).roundToInt()))
        if (display) letterSpacing = -0.02f
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
        text = value
    }

    fun rounded(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = px(radius).toFloat()
    }

    fun icon(resource: Int, size: Int, color: Int = colors.fg1): ImageView = ImageView(context).apply {
        setImageResource(resource)
        imageTintList = ColorStateList.valueOf(color)
        layoutParams = LinearLayout.LayoutParams(px(size), px(size))
    }

    /** A container that lets focus rings and the focus scale draw outside their items. */
    fun column(gravity: Int = Gravity.NO_GRAVITY): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        this.gravity = gravity
        clipChildren = false
        clipToPadding = false
    }

    fun row(gravity: Int = Gravity.CENTER_VERTICAL): LinearLayout = column(gravity).apply { orientation = LinearLayout.HORIZONTAL }

    fun frame(): FrameLayout = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }

    /** The full 1920 x 1080 design frame, centred on the panel. */
    fun screen(): FrameLayout = frame().apply {
        layoutParams = FrameLayout.LayoutParams(px(1920), px(1080), Gravity.CENTER)
    }

    /** An absolute box of the design frame. */
    fun at(x: Int, y: Int, width: Int, height: Int): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(px(width), if (height == WRAP) ViewGroup.LayoutParams.WRAP_CONTENT else px(height)).apply {
            leftMargin = px(x)
            topMargin = px(y)
        }

    /** Linear layout params in design pixels; [WRAP] and [MATCH] pass through. */
    fun size(width: Int, height: Int, left: Int = 0, top: Int = 0, weight: Float = 0f): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(dimension(width), dimension(height), weight).apply {
            leftMargin = px(left)
            topMargin = px(top)
        }

    private fun dimension(value: Int): Int = when (value) {
        WRAP -> ViewGroup.LayoutParams.WRAP_CONTENT
        MATCH -> ViewGroup.LayoutParams.MATCH_PARENT
        else -> px(value)
    }

    companion object {
        const val WRAP = -2
        const val MATCH = -1
    }
}
