package dev.xgimitv.home.saver

import android.os.SystemClock
import android.view.View
import dev.xgimitv.home.core.screensaver.Fades

/**
 * The alpha of one view over time. Not an animator: these fades hold whatever the system's animator scale says,
 * because nothing on the wall may appear at once (AC-9).
 */
internal class Fade(private val view: View) : Runnable {
    private var from = 0f
    private var to = 0f
    private var asked = false

    /** Set by the first frame, not by the request: a view that is not attached yet must not lose the start. */
    private var startMs: Long? = null
    private var durationMs = 1L
    private var done: (() -> Unit)? = null

    /** A call with the target it already has changes nothing. */
    fun to(alpha: Float, durationMs: Long, done: (() -> Unit)? = null) {
        if (asked && alpha == to) return
        asked = true
        view.removeCallbacks(this)
        from = view.alpha
        to = alpha
        startMs = null
        this.durationMs = durationMs
        this.done = done
        view.postOnAnimation(this)
    }

    fun cancel() {
        view.removeCallbacks(this)
        done = null
    }

    override fun run() {
        val now = SystemClock.uptimeMillis()
        val t = Fades.progress(now - (startMs ?: now.also { startMs = it }), durationMs)
        view.alpha = from + (to - from) * t
        if (t < 1f) view.postOnAnimation(this) else done?.invoke()
    }
}
