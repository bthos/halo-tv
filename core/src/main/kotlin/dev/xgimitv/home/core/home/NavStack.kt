package dev.xgimitv.home.core.home

enum class Screen { LOG, APPS, SETTINGS, SETTINGS_HA, SETTINGS_ABOUT_DATA, CALIBRATION, HOW_TO, ACCESS, SHELF, MOVIE, CHANNELS, RTVE, SETUP, ADD_CHANNELS,
    SAVER, SAVER_SCENE, SAVER_LIGHT, SAVER_TIME, SAVER_MUSIC, SAVER_OVERLAY, SAVER_NET }

/** A screen on the stack and the id of the item that opened it, so BACK can put focus back on that item (D-A8). */
data class NavFrame(val screen: Screen, val originId: String?)

/** What popping returned: the stack below and the id to restore focus to. */
data class NavPop(val stack: NavStack, val restoreId: String?)

/** Subscreens above Home. The empty stack is Home itself; BACK there exits nothing. */
data class NavStack(val frames: List<NavFrame> = emptyList()) {
    val top: Screen? get() = frames.lastOrNull()?.screen

    fun push(screen: Screen, originId: String?): NavStack = NavStack(frames + NavFrame(screen, originId))

    /** Null on Home. */
    fun pop(): NavPop? {
        val frame = frames.lastOrNull() ?: return null
        return NavPop(NavStack(frames.dropLast(1)), frame.originId)
    }

    companion object {
        val EMPTY = NavStack()
    }
}
