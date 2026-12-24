package dev.xgimitv.home.saver

import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import dev.xgimitv.home.R
import dev.xgimitv.home.core.screensaver.Brightness
import dev.xgimitv.home.core.screensaver.ClockSpot
import dev.xgimitv.home.core.screensaver.Fades
import dev.xgimitv.home.core.screensaver.Notice
import dev.xgimitv.home.core.screensaver.PromptVariant
import dev.xgimitv.home.core.screensaver.Sky
import dev.xgimitv.home.core.screensaver.WeatherView
import dev.xgimitv.home.ui.Ui
import dev.xgimitv.home.ui.Weight
import java.util.Date
import kotlin.math.ceil

/** Black behind text that lies on a picture. */
private const val SCRIM = 0x99000000.toInt()

/**
 * The clock: large in the middle of the night sky and on the fallback, small at the top right over everything else.
 * It comes, goes and changes place by fading: a moved clock is a new one over the old.
 */
internal class ClockView(private val ui: Ui, private val layer: FrameLayout) {
    private data class Place(val spot: ClockSpot, val size: Int, val overPicture: Boolean)

    private val format = DateFormat.getTimeFormat(ui.context)
    private var place: Place? = null
    private var text: TextView? = null

    /** [spot] null is no clock; [overPicture] puts a plate behind it. */
    fun show(spot: ClockSpot?, size: Int, overPicture: Boolean, nowMs: Long, cap: Float) {
        val next = spot?.let { Place(it, size, overPicture) }
        if (next != place) {
            place = next
            text?.let { old -> Fade(old).to(0f, Fades.SCENE_MS) { layer.removeView(old) } }
            text = next?.let(::add)
        }
        val shown = text ?: return
        val value = format.format(Date(nowMs))
        if (value != shown.text.toString()) shown.text = value
        shown.setTextColor(Brightness.dim(ui.colors.fg1, cap))
    }

    /** The width in pixels a clock at the top right takes; 0 when none stands there. */
    fun cornerWidth(): Int {
        val shown = text ?: return 0
        if (place?.spot != ClockSpot.TOP_RIGHT) return 0
        return ceil(shown.paint.measureText(shown.text, 0, shown.text.length)).toInt() + shown.paddingLeft + shown.paddingRight
    }

    private fun add(at: Place): TextView {
        val view = ui.text("", at.size, weight = Weight.DISPLAY, lineHeight = 1.2f)
        if (at.overPicture) {
            view.background = ui.rounded(SCRIM, 20)
            view.setPadding(ui.px(20), ui.px(4), ui.px(20), ui.px(4))
        }
        val params = FrameLayout.LayoutParams(-2, -2)
        if (at.spot == ClockSpot.CENTER) {
            params.gravity = Gravity.CENTER
        } else {
            params.gravity = Gravity.TOP or Gravity.END
            params.topMargin = ui.px(54)
            params.marginEnd = ui.px(96)
        }
        view.alpha = 0f
        layer.addView(view, params)
        Fade(view).to(1f, Fades.SCENE_MS)
        return view
    }
}

/** Temperature and sky at the top right, left of a clock that stands there; an icon is never alone. */
internal class WeatherOverlay(private val ui: Ui, layer: FrameLayout) {
    private val icon = ImageView(ui.context)
    private val text = ui.text("", 32)
    private val plate = ui.rounded(SCRIM, 20)
    private val row = ui.row().apply {
        setPadding(ui.px(20), 0, ui.px(20), 0)
        addView(icon, ui.size(32, 32))
        addView(text, ui.size(Ui.WRAP, Ui.WRAP, left = 12))
        alpha = 0f
    }
    private val fade = Fade(row)
    private val params = FrameLayout.LayoutParams(-2, ui.px(62), Gravity.TOP or Gravity.END).apply {
        topMargin = ui.px(54)
        marginEnd = ui.px(76)
    }
    private var iconId = 0

    init {
        layer.addView(row, params)
    }

    /** [view] null is no weather. [label] is its line. */
    fun show(view: WeatherView?, label: String?, overPicture: Boolean, clockWidth: Int, cap: Float) {
        if (view != null && label != null) {
            val id = icon(view)
            if (id != iconId) {
                iconId = id
                icon.setImageResource(id)
            }
            if (label != text.text.toString()) text.text = label
            val color = Brightness.dim(ui.colors.fg1, cap)
            text.setTextColor(color)
            icon.imageTintList = ColorStateList.valueOf(color)
            val background = plate.takeIf { overPicture }
            if (row.background !== background) {
                row.background = background
                row.setPadding(ui.px(20), 0, ui.px(20), 0)
            }
            // The plate's own padding reaches into the margin, so the words line up with the clock's.
            val end = if (clockWidth == 0) ui.px(76) else ui.px(96) + clockWidth + ui.px(16)
            if (end != params.marginEnd) {
                params.marginEnd = end
                row.layoutParams = params
            }
        }
        fade.to(if (view != null) 1f else 0f, Fades.SCENE_MS)
    }

    fun dispose() = fade.cancel()

    private fun icon(view: WeatherView): Int = when (view.now.sky) {
        Sky.CLEAR -> if (view.now.day) R.drawable.ic_sun else R.drawable.ic_moon
        Sky.PARTLY -> if (view.now.day) R.drawable.ic_cloud_sun else R.drawable.ic_cloud_moon
        Sky.CLOUDY -> R.drawable.ic_cloud
        Sky.FOG -> R.drawable.ic_cloud_fog
        Sky.DRIZZLE -> R.drawable.ic_cloud_drizzle
        Sky.RAIN, Sky.SHOWERS -> R.drawable.ic_cloud_rain
        Sky.SNOW -> R.drawable.ic_cloud_snow
        Sky.THUNDER -> R.drawable.ic_cloud_lightning
    }
}

/** The one line at the top left: why «Авто» chose, or that this is a preview. */
internal class ReceiptView(private val ui: Ui, layer: FrameLayout) {
    private val text: TextView = ui.text("", 24, ui.colors.fg2).apply { alpha = 0f }
    private val fade = Fade(text)

    init {
        layer.addView(text, ui.at(96, 54, 1000, Ui.WRAP))
    }

    fun show(value: String?, cap: Float, fadeMs: Long) {
        if (value != null) {
            if (value != text.text.toString()) text.text = value
            text.setTextColor(Brightness.dim(ui.colors.fg2, cap))
        }
        fade.to(if (value != null) 1f else 0f, fadeMs)
    }

    fun dispose() = fade.cancel()
}

/** The card of the one notice slot, 960 px wide at the bottom left; its colours are under the cap of the moment. */
internal fun noticeCard(ui: Ui, notice: Notice, cap: Float, icon: Drawable?): View {
    fun dim(color: Int) = Brightness.dim(color, cap)
    val strong = dim(ui.colors.fg1)
    val soft = dim(ui.colors.fg2)
    return ui.column(Gravity.CENTER_VERTICAL).apply {
        setPadding(ui.px(32), ui.px(22), ui.px(32), ui.px(22))
        background = ui.rounded(dim(ui.colors.surface1), 28)
        minimumHeight = ui.px(192)
        fun line(value: String, size: Int, color: Int, weight: Weight = Weight.MEDIUM, lines: Int = 1) =
            addView(ui.text(value, size, color, weight, lines, lineHeight = 1.3f), ui.size(Ui.MATCH, Ui.WRAP))
        when (notice) {
            is Notice.Card -> {
                line(notice.card.kicker, 24, soft)
                if (icon == null) {
                    line(notice.card.title, 40, strong, Weight.STRONG)
                } else {
                    addView(
                        ui.row().apply {
                            addView(ImageView(ui.context).apply { setImageDrawable(icon); imageAlpha = (cap * 255).toInt() }, ui.size(48, 48))
                            addView(ui.text(notice.card.title, 40, strong, Weight.STRONG), ui.size(0, Ui.WRAP, left = 16, weight = 1f))
                        },
                        ui.size(Ui.MATCH, Ui.WRAP),
                    )
                }
                line(notice.card.reason, 28, strong)
                line("Любая кнопка — выйти. Затем OK на главном экране", 24, soft)
            }
            is Notice.Msg -> {
                line(notice.card.receipt, 24, soft)
                line(notice.card.line, 32, strong, lines = 3)
            }
            is Notice.Prompt -> {
                val alone = notice.variant == PromptVariant.AUTO
                line(if (alone) "Экран выключится через 15 с" else "Выключить экран?", 40, strong, Weight.STRONG)
                line("Музыка продолжит играть", 28, strong)
                line("Включить — кнопка Power", 24, soft)
                line(
                    when (notice.variant) {
                        PromptVariant.DIRECT -> "OK — выключить · Назад — оставить"
                        PromptVariant.POWER_MENU -> "OK — открыть меню питания и выбрать «Display Off» · Назад — оставить"
                        PromptVariant.AUTO -> "Любая кнопка — оставить"
                    },
                    24,
                    soft,
                )
            }
        }
    }
}
