package dev.xgimitv.home.ui

import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.confirm.ArmedConfirm
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.home.Viewport
import dev.xgimitv.home.core.message.LogEntry
import dev.xgimitv.home.core.message.NotificationLog
import dev.xgimitv.home.core.text.RuText
import java.time.ZoneId

/** S2 Журнал: newest first, a window of six rows; rows only scroll, the one button clears (armed). */
class LogPage(private val activity: MainActivity, private val ui: Ui, log: NotificationLog) : Page() {
    private val entries = log.entries
    private var window = Viewport.of(entries.size, ROWS)
    private var armed = ArmedConfirm()
    private val disarmLater = Runnable { disarm() }

    private val counter = ui.text("", 24, ui.colors.fg2)
    private val clear = Button(ui, CLEAR)
    private val rows = ArrayList<View>(entries.size)
    private val list = ui.column()

    override val view: FrameLayout = ui.titled("Журнал")

    init {
        if (entries.isEmpty()) {
            view.addView(emptyCard(), ui.at(96, 150, 744, Ui.WRAP))
        } else {
            view.addView(
                ui.row().apply {
                    addView(ui.text("последние ${NotificationLog.MAX}", 24, ui.colors.fg2))
                    addView(counter, ui.size(Ui.WRAP, Ui.WRAP, left = 32))
                    addView(clear.view, ui.size(Ui.WRAP, 72, left = 48))
                },
                FrameLayout.LayoutParams(-2, ui.px(72), Gravity.END).apply {
                    topMargin = ui.px(54)
                    marginEnd = ui.px(96)
                },
            )
            FocusStyle.apply(ui, clear.view, Button.RADIUS) { focused -> if (!focused) disarm() }
            clear.view.setOnClickListener { press() }
            entries.forEachIndexed { index, entry ->
                val row = row(index, entry)
                rows += row
                list.addView(row, ui.size(Ui.MATCH, Ui.WRAP, top = if (index == 0) 0 else 16))
            }
            view.addView(list, ui.at(96, 150, 1728, Ui.WRAP))
            showWindow()
        }
    }

    /** An entry is named by its time: no message text goes into the record. */
    override fun read(): Spot {
        val at = rows.indexOfFirst { it.isFocused }
        return if (at < 0) {
            Spot(id = CLEAR_ID, index = window.focus, first = window.first)
        } else {
            Spot(id = entries[at].atMs.toString(), index = at, first = window.first)
        }
    }

    override fun focus(spot: Spot?) {
        if (entries.isEmpty()) {
            view.getChildAt(view.childCount - 1).requestFocus()
            return
        }
        if (spot?.id == null) {
            clear.view.requestFocus()
            return
        }
        val onRow = spot.id != CLEAR_ID
        val found = if (onRow) entries.indexOfFirst { it.atMs.toString() == spot.id } else -1
        val at = if (found >= 0) found else spot.index
        // The entry keeps its place on screen when newer ones have arrived above it.
        window = Viewport.at(entries.size, ROWS, at, if (onRow) at - (spot.index - spot.first) else spot.first)
        showWindow()
        if (onRow) rows[window.focus].requestFocus() else clear.view.requestFocus()
    }

    override fun onKey(code: Int): Boolean {
        if (entries.isEmpty()) return true
        val at = rows.indexOfFirst { it.isFocused }
        when (code) {
            KeyEvent.KEYCODE_DPAD_DOWN -> if (at < 0) rows[window.focus].requestFocus() else move(at + 1)
            KeyEvent.KEYCODE_DPAD_UP -> if (at == 0) clear.view.requestFocus() else if (at > 0) move(at - 1)
        }
        return true
    }

    private fun move(to: Int) {
        window = window.moved(to - window.focus)
        showWindow()
        rows[window.focus].requestFocus()
    }

    private fun showWindow() {
        rows.forEachIndexed { index, row -> row.visibility = if (index in window.visible) View.VISIBLE else View.GONE }
        counter.text = window.positionText
    }

    private fun row(index: Int, entry: LogEntry): View {
        val zone = ZoneId.systemDefault()
        val day = RuText.whenOpened(entry.atMs, System.currentTimeMillis(), zone).substringBefore(" в ")
        val source = if (day == "сегодня") entry.source else "${entry.source} · $day"
        val message: TextView = ui.text(entry.text, 32, weight = Weight.STRONG, lineHeight = 1.2f)
        val row = ui.row().apply {
            minimumHeight = ui.px(96)
            setPadding(ui.px(32), ui.px(12), ui.px(32), ui.px(12))
            background = ui.rounded(ui.colors.surface1, 20)
            addView(ui.text(RuText.clock(entry.atMs, zone), 32, weight = Weight.DISPLAY), ui.size(140, Ui.WRAP))
            addView(
                ui.column().apply {
                    val glyph = if (entry.source == MainActivity.APP_SOURCE) R.drawable.ic_alert else R.drawable.ic_bell
                    addView(
                        ui.row().apply {
                            addView(ui.icon(glyph, 24, ui.colors.fg2))
                            addView(ui.text(source, 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, left = 8))
                        },
                    )
                    addView(message, ui.size(Ui.MATCH, Ui.WRAP))
                },
                ui.size(0, Ui.WRAP, left = 24, weight = 1f),
            )
            contentDescription = "${entry.text}, $source, ${RuText.clock(entry.atMs, zone)}, ${index + 1} из ${entries.size}"
        }
        // The focused row shows the whole message; the others keep one line so six rows fit.
        FocusStyle.apply(ui, row, 20, scale = false) { focused -> message.maxLines = if (focused) 6 else 1 }
        return row
    }

    private fun emptyCard(): LinearLayout = ui.column().apply {
        setPadding(ui.px(32), ui.px(32), ui.px(32), ui.px(32))
        background = ui.rounded(ui.colors.surface3, 28)
        addView(
            ui.row().apply {
                addView(ui.icon(R.drawable.ic_bell, 24, ui.colors.fg2))
                addView(ui.text("Журнал", 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, left = 8))
            },
        )
        addView(ui.text(EMPTY, 40, weight = Weight.STRONG), ui.size(Ui.WRAP, Ui.WRAP, top = 8))
        contentDescription = EMPTY
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
    }

    private fun press() {
        val step = armed.press(System.currentTimeMillis())
        armed = step.state
        view.removeCallbacks(disarmLater)
        if (step.fire) {
            activity.clearLog()
        } else {
            clear.set(ArmedConfirm.LABEL, R.drawable.ic_alert, armed = true)
            view.postDelayed(disarmLater, ArmedConfirm.WINDOW_MS)
        }
    }

    private fun disarm() {
        view.removeCallbacks(disarmLater)
        armed = armed.onFocusLost()
        clear.set(CLEAR, null)
    }

    private companion object {
        const val ROWS = 6
        const val CLEAR_ID = "clear"
        const val CLEAR = "Очистить журнал"
        const val EMPTY = "Сообщений пока нет"
    }
}
