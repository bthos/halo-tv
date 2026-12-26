package dev.xgimitv.home.core.home

import kotlinx.serialization.Serializable

enum class Screen { LOG, APPS, SETTINGS, SETTINGS_HA, SETTINGS_HA_DETAILS, SETTINGS_ABOUT_DATA, CALIBRATION, HOW_TO, ACCESS, SHELF, MOVIE, CHANNELS, RTVE, SETUP, SETUP_HA, ADD_CHANNELS,
    SAVER, SAVER_SCENE, SAVER_LIGHT, SAVER_TIME, SAVER_MUSIC, SAVER_OVERLAY, SAVER_NET, WINDOW }

/** A screen on the stack and where the level under it stood, so BACK can put it back as it was (D-A8). */
@Serializable
data class NavFrame(val screen: Screen, val below: Spot)

/** What popping returned: the stack below and where the level shown now stood. */
data class NavPop(val stack: NavStack, val below: Spot)

/** Subscreens above Home. The empty stack is Home itself; BACK there exits nothing. */
@Serializable
data class NavStack(val frames: List<NavFrame> = emptyList()) {
    val top: Screen? get() = frames.lastOrNull()?.screen

    fun push(screen: Screen, below: Spot): NavStack = NavStack(frames + NavFrame(screen, below))

    /** Null on Home. */
    fun pop(): NavPop? {
        val frame = frames.lastOrNull() ?: return null
        return NavPop(NavStack(frames.dropLast(1)), frame.below)
    }

    companion object {
        val EMPTY = NavStack()
    }
}
