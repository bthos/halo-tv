package dev.xgimitv.home.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import dev.xgimitv.home.core.ha.DeviceFacts
import dev.xgimitv.home.core.ha.Diagnosis
import dev.xgimitv.home.core.ha.HaFlows
import dev.xgimitv.home.core.ha.HaHttp
import dev.xgimitv.home.core.ha.HaReason
import dev.xgimitv.home.core.ha.HaRequest
import dev.xgimitv.home.core.ha.HaResponse
import dev.xgimitv.home.core.ha.LinkResult
import dev.xgimitv.home.core.ha.LinkState
import dev.xgimitv.home.core.ha.UnlinkResult
import dev.xgimitv.home.core.setup.Secret
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException

/**
 * The link to Home Assistant for the life of the process. Every call to HA runs on its one thread, so link, unlink and
 * checks never overlap. Public functions are for the main thread, and so are the callbacks and [onChange]. It starts
 * only when there is a link, and does nothing while the screen is off.
 */
class HaHub(private val context: Context, private val store: HaStore) {
    private val main = Handler(Looper.getMainLooper())
    private val handler by lazy { Handler(HandlerThread("halo-ha").apply { start() }.looper) }
    private val network by lazy { Network(context) }

    /** Something S4a, the chips or the settings row show has changed. */
    var onChange: (() -> Unit)? = null

    /** A check is running. */
    @Volatile
    var checking = false
        private set

    private var started = false

    /** An unlink is on its way; the main thread's. */
    var unlinking = false
        private set

    @Volatile
    private var screenOn = true

    /** The HA thread's. */
    private var state: LinkState? = null

    private val checkTask = Runnable { check() }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action == Intent.ACTION_SCREEN_ON
            if (screenOn) checkAfresh() else handler.removeCallbacks(checkTask)
        }
    }

    fun start() {
        if (started) return
        started = true
        screenOn = context.getSystemService(PowerManager::class.java).isInteractive
        context.registerReceiver(
            screen,
            IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) },
        )
        network.watch(::checkAfresh)
        if (screenOn) checkAfresh()
    }

    private fun stop() {
        if (!started) return
        started = false
        context.unregisterReceiver(screen)
        network.unwatch()
        handler.removeCallbacks(checkTask)
    }

    /** Now, with the backoff started over: the screen is on, the network is back or «Проверить сейчас». */
    fun checkAfresh() {
        handler.post {
            state = state?.resetBackoff()
            handler.removeCallbacks(checkTask)
            check()
        }
    }

    /** Whether there is a Home Assistant at [base]; asked before the phone is sent to sign in there. */
    fun reach(base: String, done: (Boolean) -> Unit) {
        handler.post {
            val ok = HaFlows.reach(http, base)
            main.post { done(ok) }
        }
    }

    /**
     * Exchanges [code] and registers; [done] gets null or why not. When the setup screen was left meanwhile, told by
     * [wanted], nothing is kept.
     */
    fun link(base: String, clientId: String, code: Secret, wanted: () -> Boolean, done: (HaReason?) -> Unit) {
        handler.post {
            val old = store.link?.let(HaVault::open)
            val failure = when (val result = HaFlows.link(http, base, clientId, code, device())) {
                is LinkResult.Failed -> result.reason
                is LinkResult.Linked -> {
                    val sealed = if (wanted()) HaVault.seal(result.link) else null
                    if (sealed == null) {
                        HaFlows.revoke(http, listOf(base), result.link.refreshToken)
                        HaReason.NO_ANSWER
                    } else {
                        val cleartext = base.startsWith("http://")
                        store.linked(sealed, base, System.currentTimeMillis(), Diagnosis(cleartext = cleartext))
                        state = LinkState()
                        null
                    }
                }
            }
            main.post {
                done(failure)
                if (failure == null) {
                    if (started) checkAfresh() else start()
                    onChange?.invoke()
                }
            }
            // The replaced link's token leaves the user's profile.
            if (failure == null && old != null) HaFlows.revoke(http, listOf(old.base), old.refreshToken)
        }
    }

    /** Does nothing while an unlink is running: a second one would find no link and report the key as still working. */
    fun unlink(done: (UnlinkResult) -> Unit) {
        if (unlinking) return
        unlinking = true
        handler.post {
            handler.removeCallbacks(checkTask)
            val link = store.link?.let(HaVault::open)
            val result = if (link == null) {
                // Nothing can be asked of HA without the key, so nothing is proved.
                UnlinkResult.KEY_STILL_WORKS
            } else {
                HaFlows.unlink(http, link, device()) {}
            }
            store.unlinked(keyLeftOpen = result == UnlinkResult.KEY_STILL_WORKS)
            HaVault.forget()
            state = null
            main.post {
                unlinking = false
                stop()
                done(result)
                onChange?.invoke()
            }
        }
    }

    private fun check() {
        // The network can return in standby; turning the screen on checks again (AC-10).
        if (!screenOn) return
        val sealed = store.link ?: return
        val before = state ?: LinkState(relinkNeeded = store.relinkNeeded)
        if (before.relinkNeeded) return
        val link = HaVault.open(sealed)
        if (link == null) {
            store.relinkNeeded = true
            changed()
            return
        }
        checking = true
        changed()
        val outcome = HaFlows.check(http, link, before, SystemClock.elapsedRealtime())
        val now = System.currentTimeMillis()
        state = outcome.state
        store.diagnosis = store.diagnosis.after(outcome, now)
        store.relinkNeeded = outcome.state.relinkNeeded
        store.offlineSinceMs = if (outcome.sent != null) null else store.offlineSinceMs ?: now
        checking = false
        changed()
        val retry = outcome.state.retryDelayMs
        if (retry != null && outcome.sent == null && screenOn) handler.postDelayed(checkTask, retry)
    }

    private fun changed() {
        main.post { onChange?.invoke() }
    }

    private fun device() = DeviceFacts(
        androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID),
        appVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        osVersion = Build.VERSION.RELEASE,
    )

    private val http = HaHttp { request -> send(request) }

    private fun send(request: HaRequest): HaResponse {
        // `http://` goes to the home network only, whatever a name resolves to there.
        if (request.url.startsWith("http://")) {
            try {
                if (!InetAddress.getAllByName(URL(request.url).host).all(::isPrivate)) {
                    return HaResponse.failed(HaReason.NO_ANSWER)
                }
            } catch (e: IOException) {
                // Also an address that does not parse: nothing here may throw on the HA thread.
                return HaResponse.failed(reason(e))
            }
        }
        val headers = buildMap {
            if (request.method == "POST") put("Content-Type", request.contentType)
            request.bearer?.let { put("Authorization", "Bearer ${it.value}") }
        }
        val answer = Web.send(request.method, request.url, request.body, headers, CAP, DEADLINE_MS)
        val error = answer.error ?: return HaResponse(answer.status, answer.body)
        return HaResponse.failed(reason(error))
    }

    private fun reason(error: IOException): HaReason = when {
        error is UnknownHostException -> HaReason.NAME_NOT_FOUND
        error is SSLException && generateSequence<Throwable>(error) { it.cause }.any { it is CertificateException } ->
            HaReason.CERTIFICATE
        // A certificate for another name is reported without a cause.
        error.javaClass.simpleName == "SSLPeerUnverifiedException" -> HaReason.CERTIFICATE
        else -> HaReason.NO_ANSWER
    }

    private fun isPrivate(address: InetAddress): Boolean =
        address.isSiteLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address is Inet6Address && address.address[0].toInt() and 0xFE == 0xFC

    private companion object {
        const val CAP = 256 * 1024

        /** AC-2: no call takes longer. */
        const val DEADLINE_MS = 3_000
    }
}
