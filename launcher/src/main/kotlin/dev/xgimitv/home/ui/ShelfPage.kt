package dev.xgimitv.home.ui

import android.view.View
import android.widget.FrameLayout
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.shelf.FeedKind
import dev.xgimitv.home.core.shelf.SavedTitle
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.text.RuText
import java.time.ZoneId

enum class ShelfKind { CONTINUE, WATCHLIST, TRENDS }

/** S7 Полка: a grid of the user's own titles or of the TMDB rows, always from the cache first. */
class ShelfPage(private val activity: MainActivity, private val ui: Ui, private val kind: ShelfKind) : Page() {
    private val shelf = activity.app.shelf
    private val cards = LinkedHashMap<String, View>()
    private val content = ui.column()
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
        view.addView(ui.scroller(content), ui.at(80, 134, 1760, 946))
        fill()
    }

    override fun focus(restoreId: String?) {
        (cards[restoreId] ?: first)?.requestFocus()
    }

    override fun onShelfChanged(kind: FeedKind) {
        if (this.kind != ShelfKind.TRENDS || kind != FeedKind.TMDB) return
        // Rows that are on screen stay where they are; new ones apply at the next open.
        if (waiting) {
            fill()
            focus(null)
        } else {
            describeTrends()
        }
    }

    private fun fill() {
        content.removeAllViews()
        cards.clear()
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
        ui.grid(content, list.mapIndexed { index, entry -> card(entry.title, entry.title.key, "${index + 1} из ${list.size}") })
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
            ui.poster(activity.app.posters, title, position) { activity.openTitle(title, id) }
        }
        cards[id] = card
        if (first == null) first = card
        return card
    }

    private fun trends() {
        val rows = shelf.trends().filter { it.titles.isNotEmpty() }
        describeTrends()
        if (rows.isEmpty()) {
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
        }
        for (row in rows) {
            content.addView(ui.sectionLabel(row.label), ui.size(Ui.WRAP, Ui.WRAP, top = 16))
            val section = ui.column()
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
    }
}
