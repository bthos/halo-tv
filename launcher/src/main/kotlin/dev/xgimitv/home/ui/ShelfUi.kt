package dev.xgimitv.home.ui

import android.graphics.Outline
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.xgimitv.home.R
import dev.xgimitv.home.core.home.Row
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.home.find
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.TitleKind
import dev.xgimitv.home.core.shelf.TitleSource
import dev.xgimitv.home.data.Posters

/** Six of these and five gaps fill the 1728 px of a page; two rows of them fit a screen without scrolling. */
const val POSTER_WIDTH = 268
const val POSTER_HEIGHT = 400
/** Between posters: the ring of the focused one stays off its neighbours, only the faint halo reaches them. */
const val POSTER_GAP = 24
/** Between rows of posters. */
const val ROW_GAP = 32
/** Between the rows of a list: the 12 px the focus ring takes must not cover the next row. */
const val LIST_GAP = 16
const val PER_ROW = 6
const val EXPIRING = "Последняя возможность"

fun kindName(kind: TitleKind): String = when (kind) {
    TitleKind.FILM -> "фильм"
    TitleKind.SERIES -> "сериал"
    TitleKind.PROGRAMME -> "программа"
    TitleKind.EPISODE -> "выпуск"
}

fun sourceName(source: TitleSource): String = if (source == TitleSource.TMDB) "TMDB" else "RTVE"

/** The line at the right of the title: freshness, counts, what the screen is waiting for. */
fun Ui.headerRight(screen: FrameLayout): TextView = text("", 24, colors.fg2).also {
    screen.addView(
        it,
        FrameLayout.LayoutParams(-2, -2, Gravity.END).apply {
            topMargin = px(84)
            marginEnd = px(96)
        },
    )
}

fun Ui.sectionLabel(value: String): TextView = text(value, 32, weight = Weight.STRONG, lineHeight = 1.25f)

/** A button with the focus ring that does [action] on OK. */
fun Ui.action(label: String, icon: Int? = null, primary: Boolean = false, action: (Button) -> Unit): Button {
    val button = Button(this, label, icon, primary)
    FocusStyle.apply(this, button.view, Button.RADIUS)
    button.view.setOnClickListener { action(button) }
    return button
}

/** A card that tells a state in words: a title, an optional line and buttons under them. */
fun Ui.notice(title: String, line: String? = null, icon: Int = R.drawable.ic_info, vararg buttons: Button): LinearLayout =
    column().apply {
        setPadding(px(32), px(28), px(32), px(28))
        background = rounded(colors.surface3, 28)
        addView(
            row().apply {
                addView(icon(icon, 32, colors.fg1))
                addView(text(title, 32, weight = Weight.STRONG), size(Ui.WRAP, Ui.WRAP, left = 16))
            },
        )
        if (line != null) addView(text(line, 24, colors.fg2, lines = 3), size(Ui.MATCH, Ui.WRAP, top = 8))
        if (buttons.isNotEmpty()) {
            addView(
                row().apply {
                    buttons.forEachIndexed { index, button ->
                        addView(button.view, size(Ui.WRAP, 72, left = if (index == 0) 0 else 16))
                    }
                },
                size(Ui.WRAP, Ui.WRAP, top = 24),
            )
        }
    }

/**
 * The room a focused item needs beyond its bounds: ring gap 4, ring up to 8, halo 12 and the 1.04 scale of a poster.
 * A [scroller] or [strip] keeps this much around whatever it reveals, so nothing of the focus is cut at its edges.
 */
const val FOCUS_ROOM = 32

/**
 * A vertical list that scrolls with focus. It pads [content] by [FOCUS_ROOM] on every side, so its box is that much
 * larger than what it shows: place it accordingly. No more than that below, or the last item would leave a leftover.
 */
fun Ui.scroller(content: LinearLayout): ScrollView = object : ScrollView(context) {
    private val room = px(FOCUS_ROOM)

    override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect): Int {
        rect.inset(0, -room)
        // What fits without scrolling is shown from the very top: the up key at the first row leaves no leftover.
        val delta = if (rect.bottom <= height) -scrollY else super.computeScrollDeltaToGetChildRectOnScreen(rect)
        rect.inset(0, room)
        return delta
    }
}.apply {
    clipChildren = false
    // The page does not clip its children, so scrolled rows would draw over the title.
    outlineProvider = ViewOutlineProvider.BOUNDS
    clipToOutline = true
    isVerticalScrollBarEnabled = false
    isFocusable = false
    content.setPadding(px(FOCUS_ROOM), px(FOCUS_ROOM), px(FOCUS_ROOM), px(FOCUS_ROOM))
    addView(content)
}

/**
 * A row that scrolls sideways with focus; the vertical [scroller] around it does the clipping. [content] needs at least
 * [FOCUS_ROOM] of side padding: then the first and last item sit at the very ends of the scroll, and no key press is
 * spent on scrolling a leftover.
 */
fun Ui.strip(content: LinearLayout): HorizontalScrollView = object : HorizontalScrollView(context) {
    private val room = px(FOCUS_ROOM)

    override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect): Int {
        rect.inset(-room, 0)
        val delta = super.computeScrollDeltaToGetChildRectOnScreen(rect)
        rect.inset(room, 0)
        return delta
    }
}.apply {
    isHorizontalScrollBarEnabled = false
    isFocusable = false
    clipChildren = false
    addView(content)
}

private fun Ui.clipRounded(view: View, radius: Int) {
    view.outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, px(radius).toFloat())
        }
    }
    view.clipToOutline = true
}

fun Ui.posterImage(
    posters: Posters,
    url: String?,
    width: Int,
    height: Int,
    radius: Int = Tile.RADIUS,
    onShown: () -> Unit = {},
): ImageView = ImageView(context).apply {
    scaleType = ImageView.ScaleType.CENTER_CROP
    clipRounded(this, radius)
    if (url != null) posters.load(url, this, px(width), px(height), onShown)
}

/** A flat card in a poster's place: a placeholder, «Ещё», an entry whose name is gone. */
fun Ui.flatCard(value: String): FrameLayout = frame().apply {
    background = rounded(colors.surface1, Tile.RADIUS)
    addView(
        text(value, 24, colors.fg2, lines = 5).apply { gravity = Gravity.CENTER },
        FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply {
            leftMargin = px(16)
            rightMargin = px(16)
        },
    )
}

/**
 * A title as a poster. The name stands on the card until the image covers it; the focused card says name, source and
 * kind. «Последняя возможность» is words, never colour alone.
 */
fun Ui.poster(posters: Posters, title: ShelfTitle, position: String, onClick: () -> Unit): FrameLayout {
    val card = frame()
    card.background = rounded(colors.surface1, Tile.RADIUS)
    val name = text(title.name, 28, weight = Weight.STRONG, lines = 4).apply { gravity = Gravity.CENTER }
    card.addView(
        name,
        FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply {
            leftMargin = px(16)
            rightMargin = px(16)
        },
    )
    val image = posterImage(posters, title.posterUrl, POSTER_WIDTH, POSTER_HEIGHT) {
        // The image covers the whole card: what is under it is no longer drawn each frame.
        card.background = null
        name.visibility = View.GONE
    }
    card.addView(image, FrameLayout.LayoutParams(-1, -1))
    val what = "${sourceName(title.source)} · ${kindName(title.kind)}"
    val caption = column().apply {
        setPadding(px(16), px(12), px(16), px(12))
        background = rounded(colors.wall and 0x00FFFFFF or (0xE6 shl 24), 16)
        addView(text(title.name, 24, weight = Weight.STRONG, lines = 2, lineHeight = 1.15f))
        addView(text(what, 24, colors.fg2))
        visibility = View.INVISIBLE
    }
    card.addView(caption, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
    if (title.expiring) {
        card.addView(
            text(EXPIRING, 24, weight = Weight.STRONG, lines = 2, lineHeight = 1.15f).apply {
                setPadding(px(12), px(8), px(12), px(8))
                background = rounded(colors.wall, 12)
            },
            FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(px(12), px(12), px(12), 0) },
        )
    }
    card.contentDescription = listOfNotNull(title.name, what, EXPIRING.takeIf { title.expiring }, position).joinToString(", ")
    FocusStyle.apply(this, card, Tile.RADIUS) { focused -> caption.visibility = if (focused) View.VISIBLE else View.INVISIBLE }
    card.setOnClickListener { onClick() }
    return card
}

/** Six cards to a row. */
fun Ui.grid(into: LinearLayout, cards: List<View>) {
    for (chunk in cards.chunked(PER_ROW)) {
        val row = row(Gravity.TOP)
        chunk.forEachIndexed { index, card ->
            row.addView(card, size(POSTER_WIDTH, POSTER_HEIGHT, left = if (index == 0) 0 else POSTER_GAP))
        }
        into.addView(row, size(Ui.WRAP, Ui.WRAP, top = if (into.childCount == 0) 0 else ROW_GAP))
    }
}

// ---- where a page stands ----

/**
 * Runs [block] at the first pre-draw that finds this view laid out; never if it has left the window by then.
 * A stopped window skips layout but still reports pre-draws.
 */
fun View.beforeDrawLaidOut(block: () -> Unit) {
    val observer = viewTreeObserver
    observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            if (isAttachedToWindow && isLayoutRequested) return true
            // A detached view hands out an observer of its own, not the window's.
            (if (observer.isAlive) observer else viewTreeObserver).removeOnPreDrawListener(this)
            if (isAttachedToWindow) block()
            return true
        }
    })
}

fun View.afterFirstFrame(block: () -> Unit) {
    postOnAnimation { post(block) }
}

fun View.topIn(ancestor: View): Int = if (this === ancestor) 0 else top + (parent as View).topIn(ancestor)

fun View.leftIn(ancestor: View): Int = if (this === ancestor) 0 else left + (parent as View).leftIn(ancestor)

/** The y of [item] inside the viewport. */
fun ScrollView.offsetOf(item: View): Int = item.topIn(this) - scrollY

fun ScrollView.place(item: View, offset: Int) = scrollTo(0, item.topIn(this) - offset)

/** The focused entry of a page that is one list. */
fun Map<String, View>.focusedSpot(scroller: ScrollView? = null): Spot {
    val id = entries.firstOrNull { it.value.isFocused }?.key ?: return Spot()
    return Spot(id = id, index = keys.indexOf(id), offset = scroller?.offsetOf(getValue(id)) ?: 0)
}

/** The entry [spot] names in a page that is one list, or the one now in its place (AC-14). */
fun Map<String, View>.viewAt(spot: Spot): View? =
    spot.find(listOf(Row("", keys.toList())))?.let { values.elementAt(it.index) }
