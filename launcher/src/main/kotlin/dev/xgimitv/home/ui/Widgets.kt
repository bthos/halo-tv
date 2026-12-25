package dev.xgimitv.home.ui

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.R
import dev.xgimitv.home.core.confirm.ArmedConfirm
import dev.xgimitv.home.core.home.TileState

/**
 * A face and a bar along its bottom that runs from [from] to [to], as fractions of the width, so a time limit is
 * visible without colour. With animations off the bar stays full. Behind an armed item it drains over the confirm
 * window; over a held tile it fills until the hold completes.
 */
class TimedBar(
    private val color: Int,
    private val bar: Int,
    private val radius: Float,
    private val barHeight: Float,
    animate: Boolean,
    from: Float,
    to: Float,
    durationMs: Long,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private var level = if (animate) from else 1f
    private val animator = if (!animate) {
        null
    } else {
        ValueAnimator.ofFloat(from, to).apply {
            duration = durationMs
            interpolator = LinearInterpolator()
            addUpdateListener {
                level = it.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
    }

    fun stop() {
        animator?.cancel()
    }

    override fun draw(canvas: Canvas) {
        val box = RectF(bounds)
        clip.rewind()
        clip.addRoundRect(box, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        paint.color = color
        canvas.drawRect(box, paint)
        paint.color = bar
        canvas.drawRect(box.left, box.bottom - barHeight, box.left + box.width() * level, box.bottom, paint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

fun Ui.drain(radius: Int): TimedBar = TimedBar(
    colors.dangerSurface, colors.accent, px(radius).toFloat(), px(6).toFloat(), animate,
    from = 1f, to = 0f, durationMs = ArmedConfirm.WINDOW_MS,
)

/** Over a tile under a held OK: a wash from the first moment and a bar that fills until the hold completes. */
fun Ui.holdBar(radius: Int, durationMs: Long): TimedBar = TimedBar(
    colors.dangerSurface and 0x00FFFFFF or (0x80 shl 24), colors.accent, px(radius).toFloat(), px(10).toFloat(), animate,
    from = 0f, to = 1f, durationMs = durationMs,
)

/** A room or shelf tile: icon and label on top, one status line (two for a how-to) below. */
class Tile(private val ui: Ui, label: String, icon: Int, labelLines: Int = 1) {
    private val glyph = ui.icon(icon, 32)
    private val labelView = ui.text(label, 32, weight = Weight.STRONG, lines = labelLines, lineHeight = 1.15f)
    private val statusGlyph = ui.icon(R.drawable.ic_info, 24, ui.colors.fg2)
    private val statusView = ui.text("", 24, ui.colors.fg2, lines = 2, lineHeight = 1.2f)
    private val statusRow = ui.row().apply {
        addView(statusGlyph)
        addView(statusView, ui.size(0, Ui.WRAP, weight = 1f))
    }

    val view: LinearLayout = ui.column().apply {
        setPadding(ui.px(20), ui.px(20), ui.px(16), ui.px(20))
        background = ui.rounded(ui.colors.surface1, RADIUS)
        addView(
            ui.row().apply {
                addView(glyph)
                addView(labelView, ui.size(0, Ui.WRAP, left = 16, weight = 1f))
            },
            ui.size(Ui.MATCH, Ui.WRAP),
        )
        addView(View(ui.context), ui.size(Ui.MATCH, 0, weight = 1f))
        addView(statusRow, ui.size(Ui.MATCH, Ui.WRAP))
    }

    fun icon(resource: Int) = glyph.setImageResource(resource)

    fun status(text: String?, state: TileState = TileState.OFF, icon: Int? = null) {
        val colors = ui.colors
        val armed = state == TileState.ARMED
        val ink = if (armed) colors.onDangerSurface else colors.fg1
        val statusInk = when (state) {
            TileState.OFF -> colors.fg2
            TileState.ON -> colors.ok
            TileState.STALE -> colors.warn
            TileState.PENDING -> colors.fg1
            TileState.ARMED -> colors.onDangerSurface
        }
        view.background = when (state) {
            TileState.ARMED -> ui.drain(RADIUS)
            TileState.ON, TileState.PENDING -> ui.rounded(colors.surface2, RADIUS)
            TileState.OFF, TileState.STALE -> ui.rounded(colors.surface1, RADIUS)
        }
        glyph.imageTintList = android.content.res.ColorStateList.valueOf(ink)
        labelView.setTextColor(ink)
        statusRow.visibility = if (text == null) View.GONE else View.VISIBLE
        statusView.text = text.orEmpty()
        statusView.setTextColor(statusInk)
        statusGlyph.visibility = if (icon == null) View.GONE else View.VISIBLE
        if (icon != null) {
            statusGlyph.setImageResource(icon)
            statusGlyph.imageTintList = android.content.res.ColorStateList.valueOf(statusInk)
            (statusView.layoutParams as LinearLayout.LayoutParams).leftMargin = ui.px(8)
        } else {
            (statusView.layoutParams as LinearLayout.LayoutParams).leftMargin = 0
        }
    }

    companion object {
        const val RADIUS = 20
    }
}

/** A button; [Button.set] changes its face (label, icon, primary or armed) without moving it. */
class Button(private val ui: Ui, label: String, icon: Int? = null, private val primary: Boolean = false) {
    private val glyph: ImageView = ui.icon(R.drawable.ic_play, 32)
    private val labelView: TextView = ui.text(label, 32, weight = Weight.STRONG)

    val view: LinearLayout = ui.row(Gravity.CENTER).apply {
        minimumHeight = ui.px(72)
        setPadding(ui.px(32), 0, ui.px(32), 0)
        addView(glyph)
        addView(labelView)
    }

    init {
        set(label, icon)
    }

    fun set(label: String, icon: Int?, armed: Boolean = false) {
        val ink = when {
            armed -> ui.colors.onDangerSurface
            primary -> ui.colors.onAccent
            else -> ui.colors.fg1
        }
        view.background = if (armed) ui.drain(RADIUS) else ui.rounded(if (primary) ui.colors.accent else ui.colors.surface2, RADIUS)
        glyph.visibility = if (icon == null) View.GONE else View.VISIBLE
        if (icon != null) {
            glyph.setImageResource(icon)
            glyph.imageTintList = android.content.res.ColorStateList.valueOf(ink)
        }
        (labelView.layoutParams as LinearLayout.LayoutParams).leftMargin = if (icon == null) 0 else ui.px(16)
        labelView.setTextColor(ink)
        labelView.text = label
        view.contentDescription = label
    }

    companion object {
        const val RADIUS = 16
    }
}

/** The receipt line: an accent bar and one sentence of evidence (C5). */
fun Ui.receipt(text: String): LinearLayout = row().apply {
    addView(View(context).apply { setBackgroundColor(colors.accent) }, size(3, Ui.MATCH))
    addView(this@receipt.text(text, 24, colors.fg2), size(Ui.WRAP, Ui.WRAP, left = 16))
}

/**
 * A removal question over [host]: «Оставить», which has focus, and «Убрать». LEFT and RIGHT stay between the two, and
 * BACK keeps.
 */
class Question(private val ui: Ui, private val host: FrameLayout) {
    private var scrim: View? = null
    /** The view the open question is about; null when none is up. */
    var about: View? = null
        private set
    private var answers: List<View> = emptyList()

    /** [about] gets focus back when the answer is to keep. */
    fun ask(about: View, title: String, line: String, remove: () -> Unit) {
        // The release of a held OK is not a press of «Оставить»: a button clicks only for a press it saw begin.
        val keep = ui.action("Оставить", primary = true) { close() }
        val drop = ui.action("Убрать") {
            close()
            remove()
        }
        val card = ui.notice(title, line, buttons = arrayOf(keep, drop))
        val over = ui.frame().apply {
            setBackgroundColor(ui.colors.wall and 0x00FFFFFF or (0xD9 shl 24))
            addView(card, FrameLayout.LayoutParams(ui.px(900), -2, Gravity.CENTER))
        }
        scrim = over
        this.about = about
        answers = listOf(keep.view, drop.view)
        host.addView(over, FrameLayout.LayoutParams(-1, -1))
        keep.view.requestFocus()
    }

    /** True while the question is up: a D-pad key then moves between its buttons only. */
    fun onKey(code: Int): Boolean {
        if (scrim == null) return false
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) answers.first().requestFocus()
        if (code == KeyEvent.KEYCODE_DPAD_RIGHT) answers.last().requestFocus()
        return true
    }

    /** False when there was no question to close. */
    fun close(): Boolean {
        val over = scrim ?: return false
        scrim = null
        // Focus goes back first: removing the focused button would hand it to some other view for a moment.
        about?.requestFocus()
        about = null
        answers = emptyList()
        host.removeView(over)
        return true
    }
}
