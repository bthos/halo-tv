package dev.xgimitv.home.ui

import android.view.View
import android.widget.FrameLayout

/** One screen. The activity shows one at a time and hands it the remote's keys first. */
abstract class Page {
    abstract val view: View

    /** Puts focus on the item [restoreId] names, or on the page's first item. Called once the view is attached. */
    abstract fun focus(restoreId: String?)

    /** A D-pad key; false leaves it to Android's focus search. */
    open fun onKey(code: Int): Boolean = false

    /** True when the page handled BACK itself; otherwise the activity goes up one level. */
    open fun onBack(): Boolean = false
}

/** The design frame with the page title where every sub-screen has it. */
fun Ui.titled(title: String): FrameLayout = screen().apply {
    addView(text(title, 52, weight = Weight.DISPLAY, lineHeight = 1.15f), at(96, 58, 1100, Ui.WRAP))
}
