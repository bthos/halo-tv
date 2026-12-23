package dev.xgimitv.home.service

import android.accessibilityservice.AccessibilityService
import android.app.PendingIntent
import android.content.Intent
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import dev.xgimitv.home.HaloApp
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.core.system.HomeCandidate
import dev.xgimitv.home.core.system.HomeRedirect
import dev.xgimitv.home.core.system.RedirectGuard

/**
 * Brings the launcher up where a system home outranks it: on the HOME key, and when the stock home screen comes to the
 * front. It asks for no window content and hears window changes of the stock home's packages only. When the launcher
 * already is the home it does nothing.
 */
class HomeKeyService : AccessibilityService() {
    private val access get() = (application as HaloApp).access
    private var homes: List<HomeCandidate> = emptyList()
    private val guard = RedirectGuard()

    override fun onServiceConnected() {
        // Disabled ones too: a stock home that is switched back on is covered without restarting the service.
        homes = HomeRedirect.systemHomes(access.homes(DISABLED_TOO), packageName)
        serviceInfo = serviceInfo.apply {
            // An empty filter would mean every package.
            packageNames = homes.map { it.packageName }.distinct()
                .ifEmpty { listOf(this@HomeKeyService.packageName) }.toTypedArray()
        }
        if (!access.homeIsOurs()) askFrontWindow()
    }

    /**
     * A stock home that was in front before the service connected, as after boot, has announced nothing. A window of one
     * pixel takes the focus and leaves at once: the window below gets the focus back and announces itself, and
     * [onAccessibilityEvent] judges it like any other, so an app or an input in front stays there.
     */
    private fun askFrontWindow() {
        val windows = getSystemService(WindowManager::class.java)
        val probe = object : View(this) {
            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                if (hasWindowFocus) post { if (isAttachedToWindow) windows.removeView(this) }
            }
        }
        windows.addView(
            probe,
            WindowManager.LayoutParams(
                1,
                1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT,
            ),
        )
        // Without the focus it would otherwise stay, and take the keys once it got it.
        probe.postDelayed({ if (probe.isAttachedToWindow) windows.removeView(probe) }, PROBE_TIMEOUT_MS)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME || access.homeIsOurs()) return false
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) open()
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!HomeRedirect.isStockHome(event.packageName?.toString(), event.className?.toString(), homes)) return
        if (!access.homeIsOurs() && guard.allow(SystemClock.elapsedRealtime())) open()
    }

    override fun onInterrupt() = Unit

    private fun open() {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setClass(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Sent as a PendingIntent: a plain start right after HOME can be held back for seconds.
        try {
            PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT).send()
        } catch (e: PendingIntent.CanceledException) {
            startActivity(intent)
        }
    }

    private companion object {
        const val DISABLED_TOO = android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS
        const val PROBE_TIMEOUT_MS = 1_000L
    }
}
