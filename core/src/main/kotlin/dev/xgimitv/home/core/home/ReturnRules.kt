package dev.xgimitv.home.core.home

object ReturnRules {
    /** Focus handed back by the panel HOME has just closed is younger than this. */
    private const val FOCUS_HELD_MS = 500L
    private const val WAKE_RETURN_MS = 5_000L

    /** HOME goes Home only while the launcher was already in front; otherwise it is a return (AC-5). */
    fun homeGoesHome(focused: Boolean, focusedForMs: Long): Boolean = focused && focusedForMs >= FOCUS_HELD_MS

    /** A wake with a resume or intent card on the wall lands on Home, for the return it causes only (AC-23). */
    fun wakeLandsHome(cardWakeAtMs: Long?, nowMs: Long): Boolean =
        cardWakeAtMs != null && nowMs - cardWakeAtMs < WAKE_RETURN_MS
}
