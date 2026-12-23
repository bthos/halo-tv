package dev.xgimitv.home.core.confirm

/**
 * OK on an item that a held OK removes. A short press opens it; a press let go later does nothing; a press held for
 * [HOLD_MS] completes the hold, and its release does nothing either. A release or repeat of a press that began
 * somewhere else is ignored.
 */
class HoldToRemove {
    private var downAtMs: Long? = null

    /** True when a press begins here, which starts the hold; [repeat] is the key event's repeat count. */
    fun press(repeat: Int, atMs: Long): Boolean {
        if (repeat != 0) return false
        downAtMs = atMs
        return true
    }

    /** True when the release is a plain press that opens the item. */
    fun release(atMs: Long): Boolean {
        val down = downAtMs ?: return false
        downAtMs = null
        return atMs - down < TAP_MS
    }

    /** The hold time has run out: true once, when the key is still down. */
    fun complete(): Boolean = (downAtMs != null).also { downAtMs = null }

    /** Focus moved away: the press no longer counts. */
    fun cancel() {
        downAtMs = null
    }

    companion object {
        const val TAP_MS = 400L

        /** Long enough to see the tile react and let go. */
        const val HOLD_MS = 1_500L
    }
}
