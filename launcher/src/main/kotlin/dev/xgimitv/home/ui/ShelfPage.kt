package dev.xgimitv.home.ui

import android.view.View
import android.widget.FrameLayout
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.home.Row
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.home.find
import dev.xgimitv.home.core.home.keepOrder
import dev.xgimitv.home.core.shelf.FeedKind
import dev.xgimitv.home.core.shelf.SavedTitle
import dev.xgimitv.home.core.shelf.ShelfKind
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.text.RuText
import java.time.ZoneId

/** S7 Полка: a grid of the user's own titles or of the TMDB rows, always from the cache first. */
class ShelfPage(
    private val activity: MainActivity,
    private val ui: Ui,
    private val kind: ShelfKind,
    /** The order a saved list was left in; null takes it as it is now. */
    private val order: List<String>?,
) : Page() {
    private val shelf = activity.app.shelf
    private val cards = LinkedHashMap<String, View>()
    private val content = ui.column()
    private val scroller = ui.scroller(content)
    private val rows = ArrayList<Row>()
    private var first: View? = null

    /** True while the trends screen has nothing of its own to show yet. */
    private var waiting = false

    override val view: FrameLayout = ui.titled(
        when (kind) {
            ShelfKind.CONTINUE -> "Продолжить"
            ShelfKind.WATCHLIST -> "Мой список"
            ShelfKind.TRENDS -> "Тренды"
        },
    )
    private val header = ui.headerRight(view)

    init {
        view.addView(scroller, ui.at(64, 126, 1792, 954))
        fill()
    }

    override fun read(): Spot {
        val saved = if (kind == ShelfKind.TRENDS) null else rows.firstOrNull { it.key == SAVED }?.ids
        val id = cards.entries.firstOrNull { it.value.isFocused }?.key ?: return Spot(order = saved)
        val at = rows.indexOfFirst { id in it.ids }
        val row = rows[at]
        return Spot(id, row.key, at, row.ids.indexOf(id), offset = scroller.offsetOf(cards.getValue(id)), order = saved)
    }

    override fun focus(spot: Spot?) {
        // The trends are still on their way: the card is taken when they arrive.
        if (waiting && spot?.id != null && shelf.refreshing(FeedKind.TMDB)) {
            pending = spot
            first?.requestFocus()
            return
        }
        val found = spot?.find(rows)?.let { cards[rows[it.row].ids[it.index]] }
        if (found != null) restore(scroller, found, spot) else first?.requestFocus()
    }

    override fun onShelfChanged(kind: FeedKind) {
        if (this.kind != ShelfKind.TRENDS || kind != FeedKind.TMDB) return
        // Rows that are on screen stay where they are; new ones apply at the next open.
        if (waiting) {
            val wanted = pending
            pending = null
            fill()
            focus(wanted)
        } else {
            describeTrends()
        }
    }

    private fun fill() {
        content.removeAllViews()
        cards.clear()
        rows.clear()
        first = null
        waiting = false
        when (kind) {
            ShelfKind.CONTINUE -> saved(
                shelf.store.continued,
                "Ничего не открывали",
                "Здесь появятся фильмы, сериалы и выпуски, открытые с полки.",
            )
            ShelfKind.WATCHLIST -> saved(shelf.store.watchlist, "Список пуст", "Добавляйте кнопкой «В мой список» на карточке.")
            ShelfKind.TRENDS -> trends()
        }
    }

    private fun saved(list: List<SavedTitle>, empty: String, how: String) {
        if (list.isEmpty()) {
            empty(ui.notice(empty, "$how\nBACK — на Home"))
            return
        }
        header.text = RuText.count(list.size, "позиция", "позиции", "позиций")
        val kept = keepOrder(list, order) { it.title.key }
        rows += Row(SAVED, kept.map { it.title.key })
        ui.grid(content, kept.mapIndexed { index, entry -> card(entry.title, entry.title.key, "${index + 1} из ${kept.size}") })
    }

    /** A state card takes focus, so BACK and the screen reader have somewhere to start. */
    private fun empty(card: View) {
        card.isFocusable = true
        card.isFocusableInTouchMode = true
        card.defaultFocusHighlightEnabled = false
        content.addView(card, ui.size(900, Ui.WRAP))
        first = card
    }

    private fun card(title: ShelfTitle, id: String, position: String): View {
        val card = if (title.name.isEmpty()) {
            ui.flatCard(PURGED).also {
                FocusStyle.apply(ui, it, Tile.RADIUS)
                it.contentDescription = "$PURGED, $position"
            }
        } else {
            ui.poster(activity.app.posters, title, position) { activity.openTitle(title) }
        }
        cards[id] = card
        if (first == null) first = card
        return card
    }

    private fun trends() {
        val trends = shelf.trends().filter { it.titles.isNotEmpty() }
        describeTrends()
        if (trends.isEmpty()) {
            waiting = true
            if (shelf.refreshing(FeedKind.TMDB)) {
                val placeholders = List(PER_ROW) { ui.flatCard("Загружаю") }
                ui.grid(content, placeholders)
                placeholders.forEach { FocusStyle.apply(ui, it, Tile.RADIUS) }
                first = placeholders.first()
            } else {
                val title = if (shelf.online()) "Тренды не загрузились" else "Нет сети"
                val retry = ui.action("Обновить") { activity.refreshShelf(FeedKind.TMDB, force = true) }
                content.addView(ui.notice(title, icon = R.drawable.ic_cloud_off, buttons = arrayOf(retry)), ui.size(900, Ui.WRAP))
                first = retry.view
            }
            return
        }
        if (shelf.store.error("tmdb") != null) {
            val retry = ui.action("Обновить") { activity.refreshShelf(FeedKind.TMDB, force = true) }
            content.addView(retry.view, ui.size(Ui.WRAP, 72))
            cards[RETRY] = retry.view
            rows += Row(RETRY, listOf(RETRY))
        }
        for (row in trends) {
            val labelTop = if (content.childCount == 0) 0 else ROW_GAP
            content.addView(ui.sectionLabel(row.label), ui.size(Ui.WRAP, Ui.WRAP, top = labelTop))
            val section = ui.column()
            rows += Row(row.label, row.titles.take(PER_ROW * 2).map { "${row.label}:${it.key}" })
            ui.grid(
                section,
                row.titles.take(PER_ROW * 2).mapIndexed { index, title ->
                    card(title, "${row.label}:${title.key}", "${index + 1} из ${minOf(row.titles.size, PER_ROW * 2)}")
                },
            )
            content.addView(section, ui.size(Ui.WRAP, Ui.WRAP, top = 16))
        }
    }

    private fun describeTrends() {
        val at = shelf.store.refreshedAt("tmdb")
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        header.text = when {
            at == null -> ""
            shelf.store.error("tmdb") != null -> "Не удалось обновить · показан список от ${RuText.asOf(at, now, zone)}"
            else -> RuText.updatedAt(at, now, zone)
        }
    }

    private companion object {
        const val PURGED = "Название загрузится при подключении"
        const val SAVED = "saved"
        const val RETRY = "retry"
    }
}
