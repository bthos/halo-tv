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
 */
data class ArmedConfirm(private val armedAtMs: Long? = null) {
    fun isArmed(nowMs: Long): Boolean = armedAtMs != null && nowMs - armedAtMs < WINDOW_MS

    fun press(nowMs: Long): ConfirmStep =
        if (isArmed(nowMs)) ConfirmStep(ArmedConfirm(), fire = true) else ConfirmStep(ArmedConfirm(nowMs), fire = false)

    /** Milliseconds left in the window, 0 when not armed. */
    fun remainingMs(nowMs: Long): Long = if (armedAtMs == null) 0L else (armedAtMs + WINDOW_MS - nowMs).coerceAtLeast(0L)

    fun onFocusLost(): ArmedConfirm = ArmedConfirm()

    companion object {
        const val WINDOW_MS = 5_000L
        const val LABEL = "Нажмите OK ещё раз"
    }
}

/** Which things need the second OK: anything that changes the room; opening an app or an input never does. */
object ConfirmPolicy {
    /** An HA tile confirms only when `config.json` marks it risky (D-A11). */
    fun required(item: HomeItem): Boolean = item is HaTileItem && item.confirm

    /** A Tip that acts on the room always confirms. */
    fun required(tip: Tip): Boolean = tip.needsConfirm || tip.action is CardAction.HaTile
}
