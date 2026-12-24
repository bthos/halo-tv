package dev.xgimitv.home.saver

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import dev.xgimitv.home.HaloApp
import dev.xgimitv.home.core.config.Config
import dev.xgimitv.home.core.screensaver.ContextPick
import dev.xgimitv.home.core.screensaver.ContextPicker
import dev.xgimitv.home.core.screensaver.DreamSelection
import dev.xgimitv.home.core.screensaver.NetworkGate
import dev.xgimitv.home.core.screensaver.OffPath
import dev.xgimitv.home.core.screensaver.SaverFacts
import dev.xgimitv.home.core.screensaver.ScreensaverSettings
import dev.xgimitv.home.core.screensaver.SettingsCodec
import dev.xgimitv.home.core.shelf.Backdrops
import dev.xgimitv.home.core.system.LauncherIds
import java.util.concurrent.Executors

/**
 * What the screensaver keeps and uses for as long as the process lives: the settings changed on the TV, the clips,
 * the one network gate. Read-only towards everything Home writes.
 */
class Saver(private val app: HaloApp) {
    private val prefs = app.getSharedPreferences("saver", Context.MODE_PRIVATE)

    /** Bitmap decoding and cover links, one at a time. */
    val worker = Executors.newSingleThreadExecutor()

    /** Weather and lyrics requests: a slow server must not hold back the decoding. */
    val web = Executors.newSingleThreadExecutor()

    /** Every request of the screensaver goes through here; the switches are read at each one. */
    val gate = NetworkGate { settings().network }

    val clips by lazy { ClipStore(app, prefs, gate) }

    val weather by lazy { WeatherStore(prefs, gate, web) }

    /** LRCLIB asks a client to say who it is. */
    val userAgent by lazy {
        val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName
        "HaloTV/$version (https://github.com/bthos/halo-tv)"
    }

    val displayOff = DisplayOff(app)

    val stayAwake = StayAwake(app)

    /** The photographs behind the rain are taken in turn, over restarts too. */
    @Synchronized
    internal fun nextRainPhoto(): RainPhoto {
        val next = RainPhoto.entries[prefs.getInt(RAIN_PHOTO, 0) % RainPhoto.entries.size]
        prefs.edit().putInt(RAIN_PHOTO, next.ordinal + 1).apply()
        return next
    }

    /** The last run reached its time limit: Home does not start another until the remote is used. */
    var ranOut = false

    /** When a wake found a resume or intent card on the wall (`elapsedRealtime`): that return lands on Home. */
    var cardWakeAtMs: Long? = null

    /** What was set on the TV over the `screensaver` block of `config.json`. */
    fun settings(config: Config = app.files.config()): ScreensaverSettings =
        SettingsCodec.decode(stored(), config.screensaver).settings

    fun change(change: (ScreensaverSettings) -> ScreensaverSettings) {
        val before = settings()
        prefs.edit().putString(SETTINGS, SettingsCodec.overlay(stored(), before, change(before))).apply()
    }

    private fun stored(): String = prefs.getString(SETTINGS, null) ?: "{}"

    /** What the system has selected now, against what it had. */
    fun facts(config: Config = app.files.config()): SaverFacts {
        val selection = app.access.dreamSelection()
        val was = prefs.getBoolean(WAS_SELECTED, false)
        if (selection == DreamSelection.OURS && !was) prefs.edit().putBoolean(WAS_SELECTED, true).apply()
        return SaverFacts(selection, settings(config).homeOnly, was, app.access.screenOffTimeoutMs())
    }

    /** What was open before, for the context scene; [installed] maps package to label. */
    fun context(config: Config, installed: Map<String, String>, nowMs: Long): ContextPick? {
        val continued = app.shelf.store.continued
        return ContextPicker.pick(
            nowMs = nowMs,
            events = app.store.events,
            continued = continued,
            installed = installed,
            excluded = config.hidden + LauncherIds.PACKAGE,
            backdrops = Backdrops.available(continued, app.shelf.store.backdropNames(), nowMs),
            enabled = app.store.suggestions,
        )
    }

    private companion object {
        const val SETTINGS = "settings"
        const val WAS_SELECTED = "was_selected"
        const val RAIN_PHOTO = "rain_photo"
    }
}

/**
 * Keeps the system's sleep deadline ahead while a screensaver is up (AC-10). The keep-screen-on flag is not enough:
 * the system ends a dream `sleep_timeout` after the last key whatever the dream holds, and the XK03H then goes to
 * standby (seen on the unit). Releasing an `ON_AFTER_RELEASE` screen lock counts as user activity and changes no
 * light. It does not move `attentive_timeout`.
 */
class StayAwake(context: Context) {
    // Deprecated for holding the screen; still the only locks whose release counts as activity.
    @Suppress("DEPRECATION")
    private val lock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE, "halo:screensaver")

    fun poke() {
        lock.acquire(HELD_MS)
        lock.release()
    }

    private companion object {
        const val HELD_MS = 1_000L
    }
}

/**
 * Turning the projector's light off. No one-step way is verified on the XK03H, so the only path is XGIMI's power menu,
 * where the user picks «Display Off».
 */
class DisplayOff(private val context: Context) {
    private val menu = Intent("com.xgimi.action.POWER_WINDOW")
        .setComponent(ComponentName("com.xgimi.misckey", "com.xgimi.misckey.component.MiscKeyService"))

    fun path(): OffPath =
        if (context.packageManager.resolveService(menu, 0) != null) OffPath.POWER_MENU else OffPath.NONE

    fun run() {
        try {
            context.startService(menu)
        } catch (e: SecurityException) {
            Log.w("HaloTV", "the power menu cannot be opened")
        } catch (e: IllegalStateException) {
            Log.w("HaloTV", "the power menu cannot be opened")
        }
    }
}
