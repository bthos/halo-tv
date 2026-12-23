package dev.xgimitv.home.ui

import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.home.Viewport
import dev.xgimitv.home.core.playlist.Channel
import dev.xgimitv.home.core.shelf.FeedKind
import dev.xgimitv.home.core.text.RuText

/**
 * S9 Телеканалы: every channel of the sources that are on, by group. A playlist has thousands of entries, so a window
 * of [ROWS] views is rebound as focus moves. LEFT and RIGHT jump between groups.
 */
class ChannelsPage(private val activity: MainActivity, private val ui: Ui) : Page() {
    private val shelf = activity.app.shelf
    private var channels: List<Channel> = emptyList()
    private var window = Viewport.of(0, ROWS)
    private var left = false
    private var loading = true

    private val add = ui.action("Добавить каналы") { activity.openSources(ADD_ID) }
    private val list = ui.column()
    private val rows = List(ROWS) { Row(it) }
    private val counter = ui.text("", 24, ui.colors.fg2)

    override val view: FrameLayout = ui.titled("Телеканалы")

    init {
        view.addView(
            ui.row().apply {
                addView(counter)
                addView(add.view, ui.size(Ui.WRAP, 72, left = 32))
            },
            FrameLayout.LayoutParams(-2, ui.px(72), Gravity.END).apply {
                topMargin = ui.px(54)
                marginEnd = ui.px(96)
            },
        )
        rows.forEach { list.addView(it.view, ui.size(Ui.MATCH, 80, top = if (list.childCount == 0) 0 else 8)) }
        view.addView(list, ui.at(96, 156, 1728, Ui.WRAP))
        load()
    }

    override fun focus(restoreId: String?) {
        if (restoreId == ADD_ID || channels.isEmpty()) add.view.requestFocus() else rows[window.focus - window.first].view.requestFocus()
    }

    override fun onShelfChanged(kind: FeedKind) {
        // The list under focus stays as it is; new channels show at the next open.
        if (kind == FeedKind.PLAYLIST && channels.isEmpty()) load()
    }

    override fun dispose() {
        left = true
    }

    private fun load() {
        loading = true
        show()
        shelf.channels { groups ->
            if (left) return@channels
            loading = false
            channels = groups.flatMap { it.second }
            window = Viewport.of(channels.size, ROWS)
            show()
            if (channels.isNotEmpty()) focus(null)
        }
    }

    override fun onKey(code: Int): Boolean {
        val onRow = rows.any { it.view.isFocused }
        if (!onRow) {
            if (code == KeyEvent.KEYCODE_DPAD_DOWN && channels.isNotEmpty()) focus(null)
            return true
        }
        val at = window.focus
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> if (at == 0) add.view.requestFocus() else move(at - 1)
            KeyEvent.KEYCODE_DPAD_DOWN -> move(at + 1)
            KeyEvent.KEYCODE_DPAD_LEFT -> move(groupStart(groupStart(at) - 1))
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                var next = at
                while (next < channels.size && channels[next].group == channels[at].group) next++
                if (next < channels.size) move(next)
            }
        }
        return true
    }

    private fun groupStart(index: Int): Int {
        var at = index.coerceAtLeast(0)
        while (at > 0 && channels[at - 1].group == channels[at].group) at--
        return at
    }

    private fun move(to: Int) {
        window = window.moved(to - window.focus)
        show()
        focus(null)
    }

    private fun show() {
        rows.forEachIndexed { slot, row -> row.bind(window.first + slot) }
        counter.text = when {
            channels.isNotEmpty() ->
                "${window.focus + 1} из ${RuText.count(channels.size, "канал", "канала", "каналов")}"
            loading -> "Загружаю"
            else -> "Каналов нет"
        }
    }

    private inner class Row(private val slot: Int) {
        private val name: TextView = ui.text("", 32, weight = Weight.STRONG)
        private val group: TextView = ui.text("", 24, ui.colors.fg2)

        val view: LinearLayout = ui.row().apply {
            setPadding(ui.px(32), 0, ui.px(32), 0)
            background = ui.rounded(ui.colors.surface1, 20)
            addView(ui.icon(R.drawable.ic_tv, 32))
            addView(name, ui.size(0, Ui.WRAP, left = 16, weight = 1f))
            addView(group, ui.size(480, Ui.WRAP, left = 24))
            setOnClickListener { channels.getOrNull(window.first + slot)?.let(activity::openStream) }
        }

        init {
            FocusStyle.apply(ui, view, 20, scale = false)
        }

        fun bind(index: Int) {
            val channel = channels.getOrNull(index)
            view.visibility = if (channel == null) View.GONE else View.VISIBLE
            if (channel == null) return
            name.text = channel.name
            group.text = channel.group
            view.contentDescription = "${channel.name}, ${channel.group}, ${index + 1} из ${channels.size}"
        }
    }

    private companion object {
        const val ROWS = 9
        const val ADD_ID = "add"
    }
}
