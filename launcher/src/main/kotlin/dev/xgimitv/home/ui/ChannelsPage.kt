package dev.xgimitv.home.ui

import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.home.Viewport
import dev.xgimitv.home.core.playlist.Channel
import dev.xgimitv.home.core.playlist.ChannelKey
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

    /** A return asked for a place before the list was read. */
    private var restoring = false

    private val add = ui.action("Добавить каналы") { activity.openSources() }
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
        rows.forEach { list.addView(it.view, ui.size(Ui.MATCH, 80, top = if (list.childCount == 0) 0 else LIST_GAP)) }
        view.addView(list, ui.at(96, 156, 1728, Ui.WRAP))
        load()
    }

    override fun read(): Spot {
        val channel = channels.getOrNull(window.focus)
        val id = if (add.view.isFocused || channel == null) ADD_ID else ChannelKey.of(channel)
        return Spot(id = id, index = window.focus, first = window.first)
    }

    override fun focus(spot: Spot?) {
        when {
            spot?.id == null -> focusList()
            channels.isEmpty() -> {
                restoring = true
                pending = spot
                add.view.requestFocus()
            }
            else -> apply(spot)
        }
    }

    /** The same channel on the same screen row; a gone one gives the channel now in its place (AC-14). */
    private fun apply(spot: Spot) {
        val onAdd = spot.id == ADD_ID
        val at = (if (onAdd) null else ChannelKey.find(channels, spot)) ?: spot.index
        window = Viewport.at(channels.size, ROWS, at, at - (spot.index - spot.first))
        show()
        if (onAdd) add.view.requestFocus() else focusList()
    }

    private fun focusList() {
        if (channels.isEmpty()) add.view.requestFocus() else rows[window.focus - window.first].view.requestFocus()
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
            val wanted = pending
            pending = null
            when {
                channels.isEmpty() -> Unit
                wanted != null -> apply(wanted)
                // The user pressed a key while the list was being read: focus stays where it is.
                !restoring -> focusList()
            }
            restoring = false
        }
    }

    override fun onKey(code: Int): Boolean {
        val onRow = rows.any { it.view.isFocused }
        if (!onRow) {
            if (code == KeyEvent.KEYCODE_DPAD_DOWN && channels.isNotEmpty()) focusList()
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
        focusList()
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
