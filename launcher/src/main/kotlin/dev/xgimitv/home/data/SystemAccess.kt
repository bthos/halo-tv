package dev.xgimitv.home.data

import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import dev.xgimitv.home.MediaAccessService
import dev.xgimitv.home.core.screensaver.DreamSelection
import dev.xgimitv.home.core.screensaver.DreamSettings
import dev.xgimitv.home.core.system.AccessFacts
import dev.xgimitv.home.core.system.AccessRow
import dev.xgimitv.home.core.system.AccessRows
import dev.xgimitv.home.core.system.AccessibilitySettings
import dev.xgimitv.home.core.system.HomeCandidate
import dev.xgimitv.home.core.system.HomeRedirect
import dev.xgimitv.home.core.system.LauncherIds
import dev.xgimitv.home.core.system.ServiceState
import dev.xgimitv.home.core.system.SystemScreen

/** The special accesses as they are on this device, and the system screens that change them. */
class SystemAccess(private val context: Context) {
    private val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    fun rows(): List<AccessRow> {
        val role = if (Build.VERSION.SDK_INT >= 29) context.getSystemService(RoleManager::class.java) else null
        return AccessRows.of(
            AccessFacts(
                homeIsOurs = homeIsOurs(),
                homeKeyService = homeKeyService(),
                systemHomeOutranks = HomeRedirect.outranked(homes(0), context.packageName),
                homeRoleAvailable = Build.VERSION.SDK_INT >= 29 && role!!.isRoleAvailable(RoleManager.ROLE_HOME),
                homeRoleHeld = Build.VERSION.SDK_INT >= 29 && role!!.isRoleHeld(RoleManager.ROLE_HOME),
                mediaGranted = context.getSystemService(NotificationManager::class.java)
                    .isNotificationListenerAccessGranted(ComponentName(context, MediaAccessService::class.java)),
                // No row without a system screen that can choose the screensaver.
                screensaver = if (intent(SystemScreen.SCREENSAVER) == null) null else dreamSelection() == DreamSelection.OURS,
            ),
        )
    }

    /** What the system would start on idle; [DreamSelection.OFF] where the settings cannot be read. */
    fun dreamSelection(): DreamSelection = try {
        val resolver = context.contentResolver
        // Hidden constants of Settings.Secure, readable by an app on API 30.
        DreamSettings.selection(
            Settings.Secure.getString(resolver, "screensaver_enabled"),
            Settings.Secure.getString(resolver, "screensaver_components"),
            context.packageName,
            LauncherIds.DREAM_SERVICE,
        )
    } catch (e: SecurityException) {
        DreamSelection.OFF
    }

    fun screenOffTimeoutMs(): Long =
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, DEFAULT_TIMEOUT_MS).toLong()

    /** What HOME opens now is this launcher. */
    fun homeIsOurs(): Boolean =
        context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName ==
            context.packageName

    /** Every activity that answers HOME; [flags] may add the disabled ones. */
    fun homes(flags: Int): List<HomeCandidate> = context.packageManager.queryIntentActivities(home, flags).map {
        val activity = it.activityInfo
        HomeCandidate(
            activity.packageName,
            activity.targetActivity ?: activity.name,
            activity.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
            it.priority,
        )
    }

    fun homeKeyServiceOn(): Boolean = homeKeyService() == ServiceState.ON

    private fun homeKeyService(): ServiceState {
        val resolver = context.contentResolver
        return AccessibilitySettings.state(
            Settings.Secure.getInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1,
            Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            context.packageName,
            LauncherIds.HOME_KEY_SERVICE,
        )
    }

    /** The first screen of [row] this device has; [SystemScreen.SETTINGS] when it has none of the others. */
    fun screen(row: AccessRow): SystemScreen =
        row.screens.firstOrNull { it == SystemScreen.SETTINGS || intent(it) != null } ?: SystemScreen.SETTINGS

    /**
     * What opens [screen] here: the first of its candidates that is a real screen, or null when there is none.
     * The role dialog and plain Settings are not looked up.
     */
    fun intent(screen: SystemScreen): Intent? = when (screen) {
        // AccessRows offers the role only where RoleManager reports it available.
        SystemScreen.HOME_ROLE -> if (Build.VERSION.SDK_INT >= 29) {
            context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME)
        } else {
            null
        }
        SystemScreen.HOME_CHOOSER -> real(Intent(Settings.ACTION_HOME_SETTINGS))
        // Android TV builds differ: some have the screen's own activity and answer the action with a stub.
        SystemScreen.ACCESSIBILITY -> real(
            Intent().setClassName(TV_SETTINGS, "$TV_SETTINGS.system.AccessibilityActivity"),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
        )
        SystemScreen.NOTIFICATION_ACCESS -> real(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        // AOSP TV Settings has the screen under its class name; on the XK03H the action resolves to nothing.
        SystemScreen.SCREENSAVER -> real(
            Intent().setClassName(TV_SETTINGS, "$TV_SETTINGS.device.display.daydream.DaydreamActivity"),
            Intent(Settings.ACTION_DREAM_SETTINGS),
        )
        SystemScreen.SETTINGS -> Intent(Settings.ACTION_SETTINGS)
    }

    private fun real(vararg candidates: Intent): Intent? = candidates.firstOrNull {
        val handler = it.resolveActivityInfo(context.packageManager, 0)
        handler != null && handler.exported && !AccessRows.isStub(handler.packageName)
    }

    private companion object {
        const val TV_SETTINGS = "com.android.tv.settings"
        const val DEFAULT_TIMEOUT_MS = 5 * 60_000
    }
}
