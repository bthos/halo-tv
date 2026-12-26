package dev.xgimitv.home.core.confirm

import dev.xgimitv.home.core.home.HaTileItem
import dev.xgimitv.home.core.home.HomeItem
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.Tip

/** The result of one OK: the next state and whether the action fires now. */
data class ConfirmStep(val state: ArmedConfirm, val fire: Boolean)

/**
 * Second-OK confirmation (UX-R5). The first OK arms for [WINDOW_MS]; a second OK inside the window fires once and
 * disarms; an OK after the window only arms again. Moving focus away disarms, so a stray OK later cannot fire a room action.
 * The second OK fires only for the same [what] as the first: a person who was asked «открыть?» never closes.
 * An OK sooner than [MIN_GAP_MS] after arming is a bouncing key, not an answer: it neither fires nor restarts the window.
 */
data class ArmedConfirm(private val armedAtMs: Long? = null, private val what: String? = null) {
    /** A clock set back leaves nothing armed. */
    fun isArmed(nowMs: Long): Boolean = armedAtMs != null && nowMs - armedAtMs in 0 until WINDOW_MS

    fun press(nowMs: Long, what: String? = null): ConfirmStep = when {
        !isArmed(nowMs) || this.what != what -> ConfirmStep(ArmedConfirm(nowMs, what), fire = false)
        remainingMs(nowMs) > WINDOW_MS - MIN_GAP_MS -> ConfirmStep(this, fire = false)
        else -> ConfirmStep(ArmedConfirm(), fire = true)
    }

    /** Milliseconds left in the window, 0 when not armed. */
    fun remainingMs(nowMs: Long): Long = if (armedAtMs == null) 0L else (armedAtMs + WINDOW_MS - nowMs).coerceAtLeast(0L)

    fun onFocusLost(): ArmedConfirm = ArmedConfirm()

    companion object {
        const val WINDOW_MS = 5_000L
        const val MIN_GAP_MS = 400L
        const val LABEL = "Нажмите OK ещё раз"
    }
}

/** Which things need the second OK: anything that changes the room; opening an app or an input never does. */
object ConfirmPolicy {
    /** An HA tile confirms only when its owner marked it (D-A11). */
    fun required(item: HomeItem): Boolean = item is HaTileItem && item.confirm

    /** A Tip that acts on the room always confirms. */
    fun required(tip: Tip): Boolean = tip.needsConfirm || tip.action is CardAction.HaTile
}
