package dev.xgimitv.home.ui

import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.home.Viewport
import dev.xgimitv.home.core.window.WindowView
import dev.xgimitv.home.core.window.WindowViews
import java.time.ZoneId

/**
 * S14 «Окно»: cards two to a row, six rows on screen. Published views by the clock at each place from the one nearest
 * to here, then the user's own, then the card that adds one; under them a row with search and its query, and the row
 * that restores. OK opens a view in YouTube, a held OK hides a published one or removes an own one. [order] is the
 * order the user left the list in, null on a fresh open.
 */
class WindowPage(private val activity: MainActivity, private val ui: Ui, order: List<String>?) : Page() {
    private class Card(val view: View, val time: TextView?, val picture: ImageView)

    /** A row of the screen: a pair of cards or actions, or one action across both columns. */
    private class Row(val view: View, val cells: List<View>, val full: Boolean = false)

    private val store = activity.app.store

    /** Every view of the screen, hidden ones included: [Spot.order] keeps a hidden view's place for it. */
    private var listed =
        WindowViews.listed(
            activity.app.windowList.shown, store.windowOwn, order, System.currentTimeMillis(), ZoneId.systemDefault(),
        )
    private var hidden = store.windowHidden
    private var views = WindowViews.visible(listed, hidden)

    /** Cards are built once and moved between rows. */
    private val cards = HashMap<String, Card>()
    private var rows: List<Row> = emptyList()

    /** Every focusable item by its id, in screen order. */
    private val targets = LinkedHashMap<String, View>()
    private var window = Viewport.of(0, ROWS)

    /** The column UP and DOWN keep through a row that spans both. */
    private var column = 0

    /** YouTube was opened and the launcher has not been left and come back to yet: further OK does nothing. */
    var opened = false

    private val hold = HoldOk(ui)
    private val list = ui.column()

    override val view: FrameLayout = ui.titled("Окно")
    private val question = Question(ui, view)

    private val add = addCard()
    private val search = action(R.drawable.ic_search, "Найти на YouTube", "«${store.windowQuery}»") {
        if (!opened) opened = activity.openWindowSearch()
    }
    private val query = action(R.drawable.ic_pencil, "Изменить запрос", "что искать на YouTube") { activity.openWindowSearchSetup() }

    init {
        ui.headerRight(view).text = "Откроется в YouTube, запустите там. Удерживайте OK, чтобы убрать. Назад: HOME"
        view.addView(list, ui.at(96, 154, WIDTH, Ui.WRAP))
        build()
    }

    override fun read(): Spot {
        // With «Убрать?» open no item is focused: the card asked about keeps the place.
        val asked = question.about
        val id = targets.entries.firstOrNull { if (asked != null) it.value === asked else it.value.isFocused }?.key
        val index = if (id == null) 0 else targets.keys.indexOf(id)
        return Spot(id = id, index = index, order = listed.map { it.id }, first = window.first)
    }

    override fun focus(spot: Spot?) {
        // A view that is gone gives its place to the one there now; with no view left the add card is the first item.
        focusOn(spot?.let(targets::viewAt) ?: targets.values.first(), spot?.first ?: 0)
    }

    /** The page moves the focus itself: rows out of the window are gone, and nothing wraps to another row. */
    override fun onKey(code: Int): Boolean {
        if (question.onKey(code)) return true
        val at = rows.indexOfFirst { row -> row.cells.any { it.isFocused } }
        if (at < 0) return false
        val row = rows[at]
        val cell = row.cells.indexOfFirst { it.isFocused }
        val to = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> row.cells.getOrNull(cell - 1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> row.cells.getOrNull(cell + 1)
            KeyEvent.KEYCODE_DPAD_UP -> rows.getOrNull(at - 1)?.let { it.cells[minOf(column, it.cells.lastIndex)] }
            // Into a one-card last row from the right column: that card.
            KeyEvent.KEYCODE_DPAD_DOWN -> rows.getOrNull(at + 1)?.let { it.cells[minOf(column, it.cells.lastIndex)] }
            else -> return false
        }
        if (to != null) focusOn(to, window.first)
        return true
    }

    override fun onBack(): Boolean = question.close()

    /** Focus on [target], with the window at row [first] or as near to it as shows the target. */
    private fun focusOn(target: View, first: Int) {
        val at = rows.indexOfFirst { target in it.cells }
        window = Viewport.at(rows.size, ROWS, at, first)
        showWindow()
        target.requestFocus()
    }

    private fun showWindow() {
        rows.forEachIndexed { index, row ->
            row.view.visibility = if (index in window.visible) View.VISIBLE else View.GONE
            // The gap is between visible rows only, so a scrolled list starts where an unscrolled one does.
            (row.view.layoutParams as LinearLayout.LayoutParams).topMargin =
                if (index > window.first) ui.px(16) else 0
        }
    }

    /** Lays the rows out from [views] and what is hidden. Focus is lost on the way; the caller puts it back. */
    private fun build() {
        // A kept card has to leave its old row before it can join a new one.
        for (row in rows) if (!row.full) (row.view as ViewGroup).removeAllViews()
        list.removeAllViews()
        targets.clear()
        val next = ArrayList<Row>(views.size / 2 + 3)
        for (entry in views) targets[entry.id] = cards.getOrPut(entry.id) { card(entry) }.view
        targets[ADD] = add
        for (cells in targets.values.chunked(2)) next += pair(cells)
        next += pair(listOf(search, query))
        targets[SEARCH] = search
        targets[QUERY] = query
        val gone = listed.size - views.size
        if (gone > 0) {
            val restore = action(
                R.drawable.ic_undo,
                "Вернуть все виды · скрыто $gone",
                "готовые виды, которые вы скрыли",
                full = true,
            ) { restore() }
            next += Row(restore, listOf(restore), full = true)
            targets[RESTORE] = restore
        }
        rows = next
        for (row in next) list.addView(row.view, ui.size(Ui.MATCH, CARD_HEIGHT))
        tick()
    }

    private fun pair(cells: List<View>): Row {
        val row = ui.row()
        cells.forEachIndexed { index, cell ->
            row.addView(cell, ui.size(CARD_WIDTH, CARD_HEIGHT, left = if (index == 0) 0 else GUTTER))
        }
        return Row(row, cells)
    }

    /** The clocks, and what a screen reader says for each card. Text changes in place; nothing moves. */
    override fun tick() {
        val now = System.currentTimeMillis()
        val h24 = DateFormat.is24HourFormat(activity)
        views.forEachIndexed { index, entry ->
            val card = cards.getValue(entry.id)
            val position = "${index + 1} из ${views.size}"
            card.view.contentDescription = if (entry.own) {
                "${entry.place}, свой вид, $position"
            } else {
                val time = WindowViews.localTime(entry, now, h24)
                card.time!!.text = time
                "${entry.place}, ${entry.what}, источник ${entry.source}, $time, $position"
            }
        }
    }

    /** Asks for every picture again, the retry when the network returns; one already held is shown at once. */
    fun loadPictures() {
        for (entry in views) load(entry, cards.getValue(entry.id).picture)
    }

    private fun load(entry: WindowView, picture: ImageView) {
        activity.app.posters.load(
            WindowViews.thumbnail(entry),
            picture,
            ui.px(PICTURE_WIDTH),
            ui.px(PICTURE_HEIGHT),
        ) {}
    }

    // ---- hide, remove, restore ----

    private fun held(entry: WindowView) {
        val target = cards.getValue(entry.id).view
        if (entry.own) {
            question.ask(target, "Убрать «${entry.place}»?", "Вернуть можно, только добавив ссылку снова") {
                val index = views.indexOf(entry)
                store.windowOwn = store.windowOwn.filterNot { it.videoId == entry.videoId }
                // Out of the order too: added again, it goes last.
                listed = listed - entry
                cards.remove(entry.id)
                gone(index)
            }
        } else {
            val index = views.indexOf(entry)
            hidden = hidden + entry.key
            store.windowHidden = hidden
            gone(index)
            activity.windowViewHidden()
        }
    }

    /** The view at [index] has left: the cards move up, and focus stays in its place, else before it. */
    private fun gone(index: Int) {
        views = WindowViews.visible(listed, hidden)
        build()
        val next = views.getOrNull(index) ?: views.getOrNull(index - 1)
        focusOn(next?.let { targets.getValue(it.id) } ?: add, window.first)
    }

    private fun restore() {
        val back = listed.first { !it.own && it.key in hidden }
        hidden = emptySet()
        store.windowHidden = hidden
        views = WindowViews.visible(listed, hidden)
        build()
        focusOn(targets.getValue(back.id), window.first)
    }

    // ---- items ----

    private fun card(entry: WindowView): Card {
        val card = ui.frame()
        card.background = ui.rounded(ui.colors.surface1, Tile.RADIUS)
        // An empty box until the picture arrives, and for good when it does not.
        val picture = ui.posterImage(activity.app.posters, null, PICTURE_WIDTH, PICTURE_HEIGHT, PICTURE_RADIUS).apply {
            background = ui.rounded(ui.colors.surface3, PICTURE_RADIUS)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        card.addView(picture, ui.at(8, 8, PICTURE_WIDTH, PICTURE_HEIGHT))
        val time = if (entry.own) null else ui.text("", 32, lineHeight = 1.2f)
        val text = ui.column().apply {
            addView(
                ui.row().apply {
                    addView(ui.text(entry.place, 32, weight = Weight.STRONG, lineHeight = 1.2f), ui.size(0, Ui.WRAP, weight = 1f))
                    if (time != null) addView(time, ui.size(Ui.WRAP, Ui.WRAP, left = 16))
                },
                ui.size(Ui.MATCH, Ui.WRAP),
            )
            addView(ui.text(entry.what, 24, lineHeight = 1.25f), ui.size(Ui.MATCH, Ui.WRAP))
            if (!entry.own) {
                addView(ui.text("Источник: ${entry.source}", 24, ui.colors.fg2, lineHeight = 1.25f), ui.size(Ui.MATCH, Ui.WRAP))
            }
        }
        card.addView(text, textPlace())
        FocusStyle.apply(ui, card, Tile.RADIUS) { has -> if (has) column = columnOf(card) else hold.focusLost(card) }
        card.setOnClickListener { if (!opened) opened = activity.openWindow(entry) }
        hold.attach(card, if (entry.own) "убрать" else "скрыть", HELD_SCALE) { held(entry) }
        load(entry, picture)
        return Card(card, time, picture)
    }

    /** The last card of the grid: a view card with a plus where the picture is. */
    private fun addCard(): View {
        val card = ui.frame()
        card.background = ui.rounded(ui.colors.surface1, Tile.RADIUS)
        val box = ui.frame().apply {
            background = ui.rounded(ui.colors.surface3, PICTURE_RADIUS)
            addView(ui.icon(R.drawable.ic_plus, 48), FrameLayout.LayoutParams(ui.px(48), ui.px(48), Gravity.CENTER))
        }
        card.addView(box, ui.at(8, 8, PICTURE_WIDTH, PICTURE_HEIGHT))
        val text = ui.column().apply {
            addView(ui.text(ADD_TITLE, 32, weight = Weight.STRONG, lineHeight = 1.2f), ui.size(Ui.MATCH, Ui.WRAP))
            addView(ui.text(ADD_LINE, 24, ui.colors.fg2, lineHeight = 1.25f), ui.size(Ui.MATCH, Ui.WRAP))
        }
        card.addView(text, textPlace())
        card.contentDescription = "$ADD_TITLE, $ADD_LINE"
        FocusStyle.apply(ui, card, Tile.RADIUS) { has -> if (has) column = columnOf(card) }
        card.setOnClickListener { activity.openWindowView() }
        return card
    }

    /** Where a card's lines go: to the right of the picture box, centred in the card's height. */
    private fun textPlace(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL).apply {
            leftMargin = ui.px(8 + PICTURE_WIDTH + 24)
            rightMargin = ui.px(24)
        }

    /** An action: an icon, a title and a line. One across both columns leaves [column] as it was. */
    private fun action(icon: Int, title: String, line: String, full: Boolean = false, run: () -> Unit): View {
        val row = ui.row().apply {
            setPadding(ui.px(32), 0, ui.px(32), 0)
            background = ui.rounded(ui.colors.surface1, Tile.RADIUS)
            addView(ui.icon(icon, 48))
            addView(
                ui.column().apply {
                    addView(ui.text(title, 32, weight = Weight.STRONG, lineHeight = 1.2f))
                    addView(ui.text(line, 24, ui.colors.fg2, lineHeight = 1.25f))
                },
                ui.size(0, Ui.WRAP, left = 24, weight = 1f),
            )
            contentDescription = "$title, $line"
        }
        // A full row takes the ring only: scaled, it would leave the safe area.
        FocusStyle.apply(ui, row, Tile.RADIUS, scale = !full) { has -> if (has && !full) column = columnOf(row) }
        row.setOnClickListener { run() }
        return row
    }

    private fun columnOf(cell: View): Int = rows.firstOrNull { cell in it.cells }?.cells?.indexOf(cell) ?: column

    companion object {
        const val SEARCH = "window:action:search"
        private const val ADD = "window:action:add"
        private const val ADD_TITLE = "Добавить свой вид"
        private const val ADD_LINE = "ссылка на видео YouTube"
        private const val QUERY = "window:action:query"
        private const val RESTORE = "window:action:restore"
        private const val ROWS = 6
        private const val CARD_WIDTH = 840
        private const val CARD_HEIGHT = 128
        private const val GUTTER = 48
        private const val WIDTH = 2 * CARD_WIDTH + GUTTER
        private const val PICTURE_WIDTH = 199
        private const val PICTURE_HEIGHT = 112
        private const val PICTURE_RADIUS = 12
        private const val HELD_SCALE = 0.97f
    }
}
