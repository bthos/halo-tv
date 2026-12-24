package dev.xgimitv.home.ui

import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.window.WindowView
import dev.xgimitv.home.core.window.WindowViews

/** S14 «Окно»: the preset of live views, two to a row, all on screen; OK opens one in YouTube. */
class WindowPage(private val activity: MainActivity, private val ui: Ui) : Page() {
    private val views = activity.app.windowViews
    private val cards = LinkedHashMap<String, View>()
    private val times = ArrayList<TextView>(views.size)
    private val pictures = ArrayList<ImageView>(views.size)

    /** A view was opened and the launcher has not been left and come back to yet: further OK does nothing. */
    var opened = false

    override val view: FrameLayout = ui.titled("Окно")

    init {
        ui.headerRight(view).text = "Откроется в YouTube, запустите там. Назад: HOME"
        views.forEachIndexed { index, entry ->
            val card = card(entry)
            cards[entry.id] = card
            view.addView(card, ui.at(96 + index % 2 * (CARD_WIDTH + 48), 154 + index / 2 * (CARD_HEIGHT + 16), CARD_WIDTH, CARD_HEIGHT))
        }
        tick()
        loadPictures()
    }

    override fun read(): Spot = cards.focusedSpot()

    override fun focus(spot: Spot?) {
        (spot?.let(cards::viewAt) ?: cards.values.first()).requestFocus()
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
        const val CARD_WIDTH = 840
        const val CARD_HEIGHT = 128
        const val PICTURE_WIDTH = 199
        const val PICTURE_HEIGHT = 112
        const val PICTURE_RADIUS = 12
    }
}
