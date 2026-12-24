package dev.xgimitv.home.ui

import android.view.View
import android.widget.FrameLayout
import android.widget.ScrollView
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.shelf.FeedKind

/** One screen. The activity shows one at a time and hands it the remote's keys first. */
abstract class Page {
    abstract val view: View

    /**
     * Set while the spot cannot be applied yet: the scroll waits for the layout, a list or a button is still on its
     * way. Until it is applied it stays where this level stands.
     */
    protected var pending: Spot? = null

    /** Where this level stands now. */
    fun spot(): Spot = pending ?: read()

    protected open fun read(): Spot = Spot()

    /** Puts focus and scroll where [spot] says, or on the page's first item. Called once the view is attached. */
    abstract fun focus(spot: Spot?)

    /** The user's key wins over whatever arrives later. */
    fun keyPressed() {
        pending = null
    }

    /** Runs [scroll] once the page is laid out, before it is next drawn. */
    protected fun scrollBeforeDraw(spot: Spot, scroll: () -> Unit) {
        pending = spot
        view.beforeDrawLaidOut {
            if (pending !== spot) return@beforeDrawLaidOut
            scroll()
            pending = null
        }
    }

    /** Focus on [target], at the height in [scroller] that [spot] recorded. */
    protected fun restore(scroller: ScrollView, target: View, spot: Spot?) {
        target.requestFocus()
        if (spot != null) scrollBeforeDraw(spot) { scroller.place(target, spot.offset) }
    }

    /** A D-pad key; false leaves it to Android's focus search. */
    open fun onKey(code: Int): Boolean = false

    /** True when the page handled BACK itself; otherwise the activity goes up one level. */
    open fun onBack(): Boolean = false

    /** Every minute while the page is shown. */
    open fun tick() = Unit

    /** A shelf feed or a playlist source changed. Rows never move under focus. */
    open fun onShelfChanged(kind: FeedKind) = Unit

    /** The page is left or the launcher goes away: stop what only this screen may run. */
    open fun dispose() = Unit
}

/** The design frame with the page title where every sub-screen has it. */
fun Ui.titled(title: String): FrameLayout = screen().apply {
    addView(text(title, 52, weight = Weight.DISPLAY, lineHeight = 1.15f), at(96, 58, 1100, Ui.WRAP))
}
