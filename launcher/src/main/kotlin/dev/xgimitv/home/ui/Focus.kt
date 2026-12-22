package dev.xgimitv.home.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The only place that draws focus: a solid ring outside the item (4 px gap, 4 to 8 px wide by wall floor), which
 * carries focus, a soft static halo around it in the ring's tint (none on a light wall), and a 1.04 scale in 120 ms.
 * Nothing here takes layout space. Change the look of focus here.
 */
object FocusStyle {
    private const val SCALE = 1.04f
    private const val DURATION_MS = 120L
    private const val GAP = 4

    /** The halo is six flat 2 px bands, 12 px in all, fading outwards: fixed alphas, no blur. */
    private const val HALO_BAND = 2
    private val HALO_ALPHAS = IntArray(6) { band -> ((1 - 0.93.pow(6 - band)) * 255).roundToInt() }

    /**
     * Makes [view] focusable with the ring. [scale] is off for wide items, which would grow into their neighbours;
     * [inside] draws the ring within the bounds and without a halo, for the calibration wedge, whose squares touch and
     * must be judged against the wall unlit.
     */
    fun apply(ui: Ui, view: View, radius: Int, scale: Boolean = true, inside: Boolean = false, onFocus: ((Boolean) -> Unit)? = null) {
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        view.defaultFocusHighlightEnabled = false
        // The focused item draws over its neighbours so the halo is even on all sides; no outline, so no shadow.
        view.outlineProvider = null
        val width = ui.px(ui.tokens.ringWidthPx).toFloat()
        val gap = if (inside) -(ui.px(GAP) + width) else ui.px(GAP).toFloat()
        val band = if (ui.halo && !inside) ui.px(HALO_BAND).toFloat() else 0f
        view.foreground = Ring(ui.colors.ring, width, gap, ui.px(radius).toFloat(), band)
        view.setOnFocusChangeListener { v, focused ->
            v.translationZ = if (focused) 1f else 0f
            if (scale && ui.animate) {
                val target = if (focused) SCALE else 1f
                v.animate().scaleX(target).scaleY(target).setDuration(DURATION_MS).start()
            }
            onFocus?.invoke(focused)
        }
    }

    private class Ring(
        color: Int,
        private val width: Float,
        private val gap: Float,
        private val radius: Float,
        private val band: Float,
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = color
        }
        private val rect = RectF()
        private var focused = false

        override fun isStateful(): Boolean = true

        override fun onStateChange(state: IntArray): Boolean {
            val next = android.R.attr.state_focused in state
            if (next == focused) return false
            focused = next
            invalidateSelf()
            return true
        }

        override fun draw(canvas: Canvas) {
            if (!focused) return
            stroke(canvas, gap + width / 2, width, 255)
            if (band > 0f) {
                HALO_ALPHAS.forEachIndexed { index, alpha -> stroke(canvas, gap + width + band * (index + 0.5f), band, alpha) }
            }
        }

        /** A rounded rectangle whose centre line lies [out] outside the bounds. */
        private fun stroke(canvas: Canvas, out: Float, thickness: Float, alpha: Int) {
            rect.set(bounds)
            rect.inset(-out, -out)
            val corner = (radius + out).coerceAtLeast(0f)
            paint.strokeWidth = thickness
            paint.alpha = alpha
            canvas.drawRoundRect(rect, corner, corner, paint)
        }

        override fun setAlpha(alpha: Int) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
