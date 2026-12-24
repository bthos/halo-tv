package dev.xgimitv.home.ui

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.playlist.PlaylistSource
import dev.xgimitv.home.core.playlist.SourceEvent
import dev.xgimitv.home.core.playlist.SourceRules
import dev.xgimitv.home.core.playlist.SourceState
import dev.xgimitv.home.core.shelf.FeedKind
import dev.xgimitv.home.core.text.RuText
import java.time.ZoneId

/** S13 Добавить каналы: the offered sources, all off until one OK. The app keeps only their addresses. */
class SourcesPage(private val activity: MainActivity, private val ui: Ui) : Page() {
    private val shelf = activity.app.shelf
    private val list = ui.column()
    private val rows = LinkedHashMap<PlaylistSource, SourceRow>()
    private var change: Button? = null

    override val view: FrameLayout = ui.titled("Добавить каналы")
    private val header = ui.headerRight(view)

    init {
        for (source in PlaylistSource.entries) {
            val row = SourceRow(source)
            rows[source] = row
            val line = ui.row()
            line.addView(row.view, ui.size(0, 136, weight = 1f))
            if (source == PlaylistSource.OWN && shelf.config.playlist != null) {
                val button = ui.action("Изменить") { activity.openOwnPlaylist() }
                change = button
                line.addView(button.view, ui.size(Ui.WRAP, 72, left = 24))
            }
            list.addView(line, ui.size(Ui.MATCH, Ui.WRAP, top = if (list.childCount == 0) 0 else 16))
        }
        view.addView(list, ui.at(96, 150, 1728, Ui.WRAP))
        view.addView(
            ui.text("Приложение хранит только адрес списка. Каналы ведут его авторы.", 24, ui.colors.fg2),
            ui.at(96, 790, 1728, Ui.WRAP),
        )
        bind()
    }

    override fun read(): Spot = targets().focusedSpot()

    override fun focus(spot: Spot?) {
        (spot?.let(targets()::viewAt) ?: rows.values.first().view).requestFocus()
    }

    /** The source rows by id, with «Изменить» after the one it belongs to. */
    private fun targets(): Map<String, View> = buildMap {
        rows.forEach { (source, row) ->
            put(source.id, row.view)
            if (source == PlaylistSource.OWN) change?.let { put(CHANGE, it.view) }
        }
    }

    override fun onShelfChanged(kind: FeedKind) {
        if (kind == FeedKind.PLAYLIST) bind()
    }

    private fun bind() {
        var total = 0
        var on = false
        rows.values.forEach { row ->
            val state = row.bind()
            if (state is SourceState.On) {
                on = true
                total += state.channels
            }
        }
        header.text = if (on) RuText.count(total, "канал", "канала", "каналов") else "ничего не включено"
    }

    private inner class SourceRow(val source: PlaylistSource) {
        private val value: TextView = ui.text("", 28, ui.colors.fg2)
        private val retry: TextView = ui.text("OK — повторить", 24, ui.colors.fg2)

        val view: View = ui.row().apply {
            setPadding(ui.px(32), 0, ui.px(32), 0)
            background = ui.rounded(ui.colors.surface1, 20)
            addView(
                ui.column().apply {
                    addView(ui.text(source.title, 32, weight = Weight.STRONG))
                    addView(ui.text(source.line, 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, top = 8))
                },
                ui.size(0, Ui.WRAP, weight = 1f),
            )
            addView(
                ui.column(android.view.Gravity.END).apply {
                    // WRAP, not the column's default: a width that matches the parent would keep the old text's width.
                    addView(value, ui.size(Ui.WRAP, Ui.WRAP))
                    addView(retry, ui.size(Ui.WRAP, Ui.WRAP, top = 8))
                },
                ui.size(Ui.WRAP, Ui.WRAP, left = 24),
            )
            setOnClickListener {
                if (source == PlaylistSource.OWN && shelf.config.playlist == null) {
                    activity.openOwnPlaylist()
                } else {
                    shelf.sourceEvent(source, SourceEvent.Ok)
                    this@SourcesPage.bind()
                }
            }
        }

        init {
            FocusStyle.apply(ui, view, 20, scale = false) { focused ->
                if (!focused) {
                    shelf.sourceEvent(source, SourceEvent.FocusLeft)
                    bind()
                }
            }
        }

        fun bind(): SourceState {
            val state = shelf.sourceState(source)
            val text = SourceRules.value(state, System.currentTimeMillis(), ZoneId.systemDefault())
            val stale = state is SourceState.Failed || (state is SourceState.On && state.failing)
            value.text = if (stale) "⚠ $text" else text
            value.setTextColor(if (stale) ui.colors.warn else ui.colors.fg2)
            retry.visibility = if (state is SourceState.Failed) View.VISIBLE else View.GONE
            view.contentDescription = "${source.title}, ${source.line}, $text"
            return state
        }
    }

    private companion object {
        const val CHANGE = "change"
    }
}
