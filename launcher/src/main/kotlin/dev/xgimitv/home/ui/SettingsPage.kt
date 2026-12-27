package dev.xgimitv.home.ui

import android.content.res.ColorStateList
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.confirm.ArmedConfirm
import dev.xgimitv.home.core.home.AppOrder
import dev.xgimitv.home.core.home.Screen
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.legal.AboutData
import dev.xgimitv.home.core.screensaver.SaverHost
import dev.xgimitv.home.core.theme.Palette
import dev.xgimitv.home.core.theme.Theme
import dev.xgimitv.home.core.theme.WallCalibration

/** S4 Настройки: one list, label left, value right. Every change applies at once. */
class SettingsPage(private val activity: MainActivity, private val ui: Ui, about: String) : Page() {
    private val rows = LinkedHashMap<String, LinearLayout>()
    private val list = ui.column()
    private val scroller = ui.scroller(list)
    private var armed = ArmedConfirm()
    private val disarmLater = Runnable { disarm() }
    private var forgetValue: TextView? = null

    override val view: FrameLayout = ui.titled("Настройки")

    init {
        val store = activity.app.store
        themeRow(store.theme)
        row("wall", "Стена", WallCalibration.summary(store.wall)) { activity.show(Screen.CALIBRATION) }
        row("suggestions", "Предложения", if (store.suggestions) "включены" else "выключены") {
            store.suggestions = !store.suggestions
            activity.settingsChanged()
        }
        forgetValue = row("forget", "Забыть историю использования", "", chevron = false) { pressForget() }
        row("order", "Порядок приложений", if (store.appOrder == AppOrder.USAGE) "по использованию" else "по алфавиту") {
            store.appOrder = if (store.appOrder == AppOrder.USAGE) AppOrder.ALPHA else AppOrder.USAGE
            activity.settingsChanged()
        }
        val confirm = if (store.confirmRemoval) "включено" else "выключено"
        row("confirm_removal", "Спрашивать перед удалением из дока", confirm) {
            store.confirmRemoval = !store.confirmRemoval
            activity.settingsChanged()
        }
        row("ha", "Home Assistant", haSummary(activity.app.haStore.state)) { activity.show(Screen.SETTINGS_HA) }
        val accesses = activity.app.access.rows()
        row("access", "Доступы", "включено ${accesses.count { it.on }} из ${accesses.size}") {
            activity.show(Screen.ACCESS)
        }
        val saver = activity.app.saver
        val scene = SaverPage.sceneName(saver.settings().pinned)
        row("saver", "Заставка", SaverHost.summary(saver.facts(), scene)) { activity.show(Screen.SAVER) }
        row("shelf", "Полка", "о данных") { activity.show(Screen.SETTINGS_ABOUT_DATA) }
        row("howto", "Как управлять", "показать схему") { activity.show(Screen.HOW_TO) }
        row("system", "Система", "настройки Android") { activity.openSystemSettings() }
        row("about", "О приложении", about, chevron = false, onClick = null)
        // More rows than fit: the list scrolls with focus.
        view.addView(scroller, ui.at(64, 126, 1264, 954))
    }

    override fun read(): Spot = rows.focusedSpot(scroller)

    override fun focus(spot: Spot?) = restore(scroller, spot?.let(rows::viewAt) ?: rows.values.first(), spot)

    private fun row(id: String, label: String, value: String, chevron: Boolean = true, onClick: (() -> Unit)?): TextView {
        val valueView = ui.text(value, 28, ui.colors.fg2)
        add(id, label) {
            addView(valueView)
            if (chevron) addView(ui.icon(R.drawable.ic_chevron, 28, ui.colors.fg2), ui.size(28, 28, left = 16))
        }
        rows.getValue(id).apply {
            contentDescription = if (value.isEmpty()) label else "$label, $value"
            if (onClick != null) setOnClickListener { onClick() }
        }
        return valueView
    }

    private fun add(id: String, label: String, value: LinearLayout.() -> Unit) {
        val row = ui.row().apply {
            setPadding(ui.px(32), 0, ui.px(32), 0)
            background = ui.rounded(ui.colors.surface1, 20)
            addView(ui.text(label, 32, weight = Weight.STRONG), ui.size(0, Ui.WRAP, weight = 1f))
            value()
        }
        rows[id] = row
        // Ring only: 4 % of a 1200 px row would cross the safe area.
        FocusStyle.apply(ui, row, 20, scale = false) { focused -> if (!focused && id == "forget") disarm() }
        list.addView(row, ui.size(1200, 80, top = if (list.childCount == 0) 0 else LIST_GAP))
    }

    /** Five swatches; OK or RIGHT takes the next theme, LEFT the previous one. */
    private fun themeRow(current: Theme) {
        add("theme", "Тема") {
            for (theme in Theme.entries) {
                val selected = theme == current
                addView(
                    ui.row().apply {
                        setPadding(ui.px(16), ui.px(6), ui.px(16), ui.px(6))
                        if (selected) background = ui.rounded(ui.colors.surface3, 999)
                        addView(
                            View(ui.context).apply { background = ui.rounded(Palette.of(theme, activity.app.store.wall.floor).accent, 999) },
                            ui.size(24, 24),
                        )
                        addView(ui.text(name(theme), 24), ui.size(Ui.WRAP, Ui.WRAP, left = 8))
                        if (selected) addView(ui.icon(R.drawable.ic_check, 24), ui.size(24, 24, left = 8))
                    },
                )
            }
        }
        val row = rows.getValue("theme")
        row.contentDescription = "Тема, ${name(current)}"
        row.setOnClickListener { pick(current, 1) }
        row.setOnKeyListener { _, code, event ->
            val step = when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT -> -1
                KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                else -> return@setOnKeyListener false
            }
            if (event.action == KeyEvent.ACTION_DOWN) pick(current, step)
            true
        }
    }

    private fun pick(current: Theme, step: Int) {
        activity.app.store.theme = Theme.entries[(current.ordinal + step).mod(Theme.entries.size)]
        activity.settingsChanged()
    }

    private fun name(theme: Theme): String = theme.name.lowercase().replaceFirstChar { it.uppercase() }

    private fun pressForget() {
        val step = armed.press(System.currentTimeMillis())
        armed = step.state
        view.removeCallbacks(disarmLater)
        if (step.fire) {
            disarm()
            activity.forgetHistory()
            forgetValue?.text = "история удалена"
        } else {
            face(true)
            view.postDelayed(disarmLater, ArmedConfirm.WINDOW_MS)
        }
    }

    private fun disarm() {
        view.removeCallbacks(disarmLater)
        armed = armed.onFocusLost()
        face(false)
    }

    private fun face(isArmed: Boolean) {
        val row = rows.getValue("forget")
        val ink = if (isArmed) ui.colors.onDangerSurface else ui.colors.fg1
        row.background = if (isArmed) ui.drain(20) else ui.rounded(ui.colors.surface1, 20)
        (row.getChildAt(0) as TextView).setTextColor(ink)
        forgetValue?.apply {
            text = if (isArmed) ArmedConfirm.LABEL else ""
            setTextColor(if (isArmed) ink else ui.colors.fg2)
        }
        row.contentDescription = if (isArmed) ArmedConfirm.LABEL else "Забыть историю использования"
    }
}

/** S4b «О данных»: the TMDB notice and logo the licence asks for, under the larger Halo TV mark. */
class AboutDataPage(ui: Ui, providerDataShown: Boolean) : Page() {
    private val card: LinearLayout = ui.column().apply {
        setPadding(ui.px(48), ui.px(40), ui.px(48), ui.px(40))
        background = ui.rounded(ui.colors.surface3, 28)
        addView(wordmark(ui), ui.size(250, 64))
        addView(
            ui.row().apply {
                addView(ui.icon(R.drawable.ic_info, 24, ui.colors.fg2))
                addView(ui.text("Полка", 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, left = 8))
            },
            ui.size(Ui.WRAP, Ui.WRAP, top = 32),
        )
        // With a key, a TMDB card can show watch providers.
        val lines = AboutData.lines(providerDataShown)
        lines.forEachIndexed { index, line ->
            addView(ui.text(line, 24, lines = 4), ui.size(Ui.MATCH, Ui.WRAP, top = 16))
            // Under the TMDB notice and its gloss.
            if (index == 1) addView(tmdbLogo(ui), ui.size(Ui.WRAP, Ui.WRAP, top = 16))
        }
        contentDescription = lines.joinToString(" ")
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
    }

    // The credits are taller than the screen: the card scrolls under the title.
    private val scroller = ScrollView(ui.context).apply {
        isVerticalScrollBarEnabled = false
        isFocusable = false
        addView(card)
    }
    private val step = ui.px(240)

    override val view: FrameLayout = ui.titled("О данных").apply {
        addView(scroller, ui.at(96, 150, 1200, 876))
    }

    override fun onKey(code: Int): Boolean {
        when (code) {
            KeyEvent.KEYCODE_DPAD_DOWN -> scroller.smoothScrollBy(0, step)
            KeyEvent.KEYCODE_DPAD_UP -> scroller.smoothScrollBy(0, -step)
            else -> return false
        }
        return true
    }

    override fun focus(spot: Spot?) {
        card.requestFocus()
    }
}

/**
 * TMDB's approved logos are all the green-to-blue gradient, made for its dark blue. It is not recoloured: on a light
 * wall it sits on a plate of that blue.
 */
private fun tmdbLogo(ui: Ui): View = ui.frame().apply {
    if (!ui.halo) {
        setPadding(ui.px(16), ui.px(12), ui.px(16), ui.px(12))
        background = ui.rounded(TMDB_DARK_BLUE, 8)
    }
    addView(
        ImageView(ui.context).apply {
            setImageResource(R.drawable.tmdb_logo)
            contentDescription = "Логотип TMDB"
        },
        FrameLayout.LayoutParams(ui.px(185), ui.px(24)),
    )
}

private const val TMDB_DARK_BLUE = 0xFF0D253F.toInt()

/** The one wordmark ([R.drawable.wordmark]) with its halo; on a light wall the halo goes and the mark turns to ink. */
private fun wordmark(ui: Ui): View = ui.frame().apply {
    if (ui.halo) addView(ImageView(ui.context).apply { setImageResource(R.drawable.wordmark_glow) }, FrameLayout.LayoutParams(-1, -1))
    addView(
        ImageView(ui.context).apply {
            setImageResource(R.drawable.wordmark)
            if (!ui.halo) imageTintList = ColorStateList.valueOf(ui.colors.fg1)
            contentDescription = "Halo TV"
        },
        FrameLayout.LayoutParams(-1, -1),
    )
}
