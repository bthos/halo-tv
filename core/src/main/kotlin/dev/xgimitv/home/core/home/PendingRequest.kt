package dev.xgimitv.home.core.home

sealed interface TileOutcome {
    data object StillPending : TileOutcome

    /** HA answered: this is the new state. */
    data class Updated(val status: TileStatus) : TileOutcome

    /** No answer in time: [restored] is the state before the press, [message] goes on a failure card. */
    data class Failed(val restored: TileStatus, val message: String) : TileOutcome
}

/**
 * An HA tile never flips optimistically (UX §4.6, UX-R7): while waiting it shows «отправляю…» and keeps [previous] in
 * reserve. Only HA's answer changes the state, even an answer that arrives after the timeout.
 */
data class PendingRequest(val previous: TileStatus, val sentAtMs: Long) {
    val shown: TileStatus = TileStatus(TileState.PENDING, "отправляю…")

    fun resolve(report: TileStatus?, nowMs: Long): TileOutcome = when {
        report != null -> TileOutcome.Updated(report)
        nowMs - sentAtMs >= TIMEOUT_MS -> TileOutcome.Failed(previous, FAILURE_MESSAGE)
        else -> TileOutcome.StillPending
    }

    companion object {
        const val TIMEOUT_MS = 3_000L
        const val FAILURE_MESSAGE = "Запрос не отправлен. Home Assistant не отвечает."
    }
}
