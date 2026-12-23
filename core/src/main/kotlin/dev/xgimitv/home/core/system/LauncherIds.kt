package dev.xgimitv.home.core.system

object LauncherIds {
    const val PACKAGE = "dev.xgimitv.home"

    /** Full class name of the accessibility service that sees the HOME key. */
    const val HOME_KEY_SERVICE = "dev.xgimitv.home.service.HomeKeyService"

    /** Full class name of the notification listener whose access lets the launcher see media sessions. */
    const val MEDIA_LISTENER = "dev.xgimitv.home.MediaAccessService"

    /** Full class name of the screensaver. Never rename it: the system stores it as the user's choice. */
    const val DREAM_SERVICE = "dev.xgimitv.home.saver.HaloDreamService"
}

/** Packages no handover may ever disable or uninstall, whatever a profile says. Observed on the XK03H (docs/devices). */
object KeepList {
    val builtin: Set<String> = setOf(
        "com.xgimi.upgrade", // OTA
        "com.xgimi.xrmservice", // key handler
        "com.xgimi.tvinput", // input
        "com.xgimi.xhplayer", // HDMI player
        "com.xgimi.autokst", // keystone
        "com.xgimi.misckey",
        "com.xgimi.windowsystem",
    )
}
