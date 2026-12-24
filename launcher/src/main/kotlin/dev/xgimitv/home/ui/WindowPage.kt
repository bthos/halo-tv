package dev.xgimitv.home.ui

import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.home.Viewport
import dev.xgimitv.home.core.home.keepOrder
import dev.xgimitv.home.core.window.WindowView
import dev.xgimitv.home.core.window.WindowViews

/**
 * S14 «Окно»: the live views by the time of day at each place, two to a row, six rows on screen; OK opens one in
 * YouTube. [order] is the order the user left the list in, null on a fresh open.
 */
class WindowPage(private val activity: MainActivity, private val ui: Ui, order: List<String>?) : Page() {
    private val views =
        keepOrder(WindowViews.ordered(activity.app.windowList.shown, System.currentTimeMillis()), order) { it.id }
    private val rows = ArrayList<View>((views.size + 1) / 2)
    private var window = Viewport.of((views.size + 1) / 2, ROWS)
    private val cards = LinkedHashMap<String, View>()
    private val times = ArrayList<TextView>(views.size)
    private val pictures = ArrayList<ImageView>(views.size)

    /** A view was opened and the launcher has not been left and come back to yet: further OK does nothing. */
    var opened = false

    override val view: FrameLayout = ui.titled("Окно")

    init {
        ui.headerRight(view).text = "Откроется в YouTube, запустите там. Назад: HOME"
        val list = ui.column()
        views.chunked(2).forEachIndexed { rowIndex, pair ->
            val row = ui.row()
            pair.forEachIndexed { column, entry ->
                val card = card(entry)
                cards[entry.id] = card
                row.addView(card, ui.size(CARD_WIDTH, CARD_HEIGHT, left = if (column == 0) 0 else 48))
            }
            rows += row
            list.addView(row, ui.size(Ui.MATCH, Ui.WRAP, top = if (rowIndex == 0) 0 else 16))
        }
        view.addView(list, ui.at(96, 154, 2 * CARD_WIDTH + 48, Ui.WRAP))
        showWindow()
        tick()
        loadPictures()
    }

    override fun read(): Spot = cards.focusedSpot().copy(order = views.map { it.id }, first = window.first)

    override fun focus(spot: Spot?) {
        val target = spot?.let(cards::viewAt) ?: cards.values.first()
        focusOn(cards.values.indexOf(target), spot?.first ?: 0)
    }

    /** The page moves the focus itself: rows out of the window are gone, and nothing wraps to another row. */
    override fun onKey(code: Int): Boolean {
        val at = cards.values.indexOfFirst { it.isFocused }
        if (at < 0) return false
        val to = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (at % 2 == 1) at - 1 else at
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (at % 2 == 0 && at + 1 < views.size) at + 1 else at
            KeyEvent.KEYCODE_DPAD_UP -> if (at >= 2) at - 2 else at
            // Into a one-card last row from the right column: that card.
            KeyEvent.KEYCODE_DPAD_DOWN -> if (at / 2 < rows.lastIndex) minOf(at + 2, views.lastIndex) else at
            else -> return false
        }
        if (to != at) focusOn(to, window.first)
        return true
    }

    /** Focus on card [index], with the window at row [first] or as near to it as shows the card. */
    private fun focusOn(index: Int, first: Int) {
        window = Viewport.at(rows.size, ROWS, index / 2, first)
        showWindow()
        cards.values.elementAt(index).requestFocus()
    }

    private fun showWindow() {
        rows.forEachIndexed { index, row -> row.visibility = if (index in window.visible) View.VISIBLE else View.GONE }
    }

    /** The clocks, and what a screen reader says for each card. Text changes in place; nothing moves. */
    override fun tick() {
        val now = System.currentTimeMillis()
        val h24 = DateFormat.is24HourFormat(activity)
        views.forEachIndexed { index, entry ->
            val time = WindowViews.localTime(entry, now, h24)
            times[index].text = time
            cards.getValue(entry.id).contentDescription =
                "${entry.place}, ${entry.what}, источник ${entry.source}, $time, ${index + 1} из ${views.size}"
        }
    }

    /** Asks for every picture; one that is already held is shown at once. Also the retry when the network returns. */
    fun loadPictures() {
        views.forEachIndexed { index, entry ->
            activity.app.posters.load(
                WindowViews.thumbnail(entry),
                pictures[index],
                ui.px(PICTURE_WIDTH),
                ui.px(PICTURE_HEIGHT),
            ) {}
        }
    }

    private fun card(entry: WindowView): View {
        val card = ui.frame()
        card.background = ui.rounded(ui.colors.surface1, Tile.RADIUS)
        // An empty box until the picture arrives, and for good when it does not.
        val picture = ui.posterImage(activity.app.posters, null, PICTURE_WIDTH, PICTURE_HEIGHT, PICTURE_RADIUS).apply {
            background = ui.rounded(ui.colors.surface3, PICTURE_RADIUS)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        pictures += picture
        card.addView(picture, ui.at(8, 8, PICTURE_WIDTH, PICTURE_HEIGHT))
        val time = ui.text("", 32, lineHeight = 1.2f)
        times += time
        val text = ui.column().apply {
            addView(
                ui.row().apply {
                    addView(ui.text(entry.place, 32, weight = Weight.STRONG, lineHeight = 1.2f), ui.size(0, Ui.WRAP, weight = 1f))
                    addView(time, ui.size(Ui.WRAP, Ui.WRAP, left = 16))
                },
                ui.size(Ui.MATCH, Ui.WRAP),
            )
            addView(ui.text(entry.what, 24, lineHeight = 1.25f), ui.size(Ui.MATCH, Ui.WRAP))
            addView(ui.text("Источник: ${entry.source}", 24, ui.colors.fg2, lineHeight = 1.25f), ui.size(Ui.MATCH, Ui.WRAP))
        }
        card.addView(
            text,
            FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL).apply {
                leftMargin = ui.px(8 + PICTURE_WIDTH + 24)
                rightMargin = ui.px(24)
            },
        )
        FocusStyle.apply(ui, card, Tile.RADIUS)
        card.setOnClickListener { if (!opened) opened = activity.openWindow(entry) }
        return card
    }

    private companion object {
        const val ROWS = 6
        const val CARD_WIDTH = 840
        const val CARD_HEIGHT = 128
        const val PICTURE_WIDTH = 199
        const val PICTURE_HEIGHT = 112
        const val PICTURE_RADIUS = 12
    }
}
