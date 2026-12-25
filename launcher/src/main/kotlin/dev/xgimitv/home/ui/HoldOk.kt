package dev.xgimitv.home.ui

import android.animation.ValueAnimator
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.LinearInterpolator
import dev.xgimitv.home.core.confirm.HoldToRemove

/**
 * Hold OK on an item of a page: it reacts from the first moment and for as long as the key is down, and a short press
 * clicks it. The key is handled here, so the view's own click and long click never fire from the remote. One per page.
 */
class HoldOk(private val ui: Ui) {
    /** The view under a held OK, and what has to be undone when the hold ends. */
    private class Held(val target: View, val fill: TimedBar, val shrink: ValueAnimator?, val complete: Runnable)

    private val hold = HoldToRemove()
    private var held: Held? = null

    /** [label] names the hold to an accessibility service; [heldScale] is how far [target] shrinks under it. */
    fun attach(target: View, label: String, heldScale: Float, completed: () -> Unit) {
        // For an accessibility service's long click; a remote never gets this far.
        target.setOnLongClickListener {
            completed()
            true
        }
        target.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, label))
            }
        }
        target.setOnKeyListener { _, code, event ->
            if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER && code != KeyEvent.KEYCODE_NUMPAD_ENTER) {
                return@setOnKeyListener false
            }
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (hold.press(event.repeatCount, event.eventTime)) start(target, heldScale, completed)
            } else {
                val open = hold.release(event.eventTime)
                end()
                if (open) target.performClick()
            }
            true
        }
    }

    /** Focus has left [target]: a press on it no longer counts. */
    fun focusLost(target: View) {
        if (held?.target === target) end()
    }

    private fun start(target: View, heldScale: Float, completed: () -> Unit) {
        val fill = ui.holdBar(Tile.RADIUS, HoldToRemove.HOLD_MS)
        fill.setBounds(0, 0, target.width, target.height)
        target.overlay.add(fill)
        val shrink = if (!ui.animate) {
            null
        } else {
            ValueAnimator.ofFloat(target.scaleX, heldScale).apply {
                duration = HoldToRemove.HOLD_MS
                interpolator = LinearInterpolator()
                addUpdateListener {
                    target.scaleX = it.animatedValue as Float
                    target.scaleY = target.scaleX
                }
                start()
            }
        }
        val complete = Runnable {
            if (!hold.complete()) return@Runnable
            end()
            // Not when something else has come over the page while the key was down.
            if (target.isFocused && target.hasWindowFocus()) completed()
        }
        held = Held(target, fill, shrink, complete)
        target.postDelayed(complete, HoldToRemove.HOLD_MS)
    }

    private fun end() {
        val current = held ?: return
        held = null
        hold.cancel()
        current.target.removeCallbacks(current.complete)
        current.target.overlay.remove(current.fill)
        current.fill.stop()
        current.shrink?.let {
            it.cancel()
            val scale = if (current.target.isFocused) FocusStyle.SCALE else 1f
            current.target.animate().scaleX(scale).scaleY(scale).setDuration(FocusStyle.DURATION_MS).start()
        }
    }
}
