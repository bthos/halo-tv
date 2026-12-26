package dev.xgimitv.home.core.ha

/** When a new link is needed, and when to try again (AC-2, AC-9). */
data class LinkState(
    val relinkNeeded: Boolean = false,
    val reason: HaReason? = null,
    /** The first of the empty answers of a running HA, while no good answer came after it. */
    private val emptySinceMs: Long? = null,
    private val failures: Int = 0,
) {
    /** Null: nothing to retry. */
    val retryDelayMs: Long?
        get() = if (relinkNeeded || failures == 0) null else minOf(FIRST_RETRY_MS shl minOf(failures - 1, 10), MAX_RETRY_MS)

    /** [running]: HA says it has started with `mobile_app` loaded. Without that an empty answer means nothing. */
    fun onWebhook(answer: HaAnswer, atMs: Long, running: Boolean): LinkState = when (answer) {
        HaAnswer.OK -> LinkState()
        HaAnswer.GONE -> LinkState(relinkNeeded = true, reason = HaReason.DEVICE_DELETED)
        HaAnswer.EMPTY -> when {
            !running -> onFailure(HaReason.NO_ANSWER).copy(emptySinceMs = null)
            emptySinceMs != null && atMs - emptySinceMs >= EMPTY_APART_MS ->
                LinkState(relinkNeeded = true, reason = HaReason.DEVICE_DELETED)
            else -> onFailure(HaReason.NO_ANSWER).copy(emptySinceMs = emptySinceMs ?: atMs)
        }
        HaAnswer.BAD, HaAnswer.UNREACHABLE -> onFailure(HaReason.NO_ANSWER)
    }

    /** A revoked token or a deleted device needs a new link; anything else is tried again. */
    fun onFailure(reason: HaReason): LinkState = copy(
        relinkNeeded = relinkNeeded || reason == HaReason.SIGN_IN_REJECTED || reason == HaReason.DEVICE_DELETED,
        reason = reason,
        failures = failures + 1,
    )

    /** The network is back or the screen is on. */
    fun resetBackoff(): LinkState = copy(failures = 0)

    private companion object {
        const val FIRST_RETRY_MS = 1_000L
        const val MAX_RETRY_MS = 300_000L
        const val EMPTY_APART_MS = 60_000L
    }
}
