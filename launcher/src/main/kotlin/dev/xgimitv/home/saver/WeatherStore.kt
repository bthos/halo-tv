package dev.xgimitv.home.saver

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.xgimitv.home.core.screensaver.NetFeature
import dev.xgimitv.home.core.screensaver.NetworkGate
import dev.xgimitv.home.core.screensaver.NetworkLimits
import dev.xgimitv.home.core.screensaver.OpenMeteo
import dev.xgimitv.home.core.screensaver.Place
import dev.xgimitv.home.core.screensaver.Retry
import dev.xgimitv.home.core.screensaver.WeatherCache
import dev.xgimitv.home.core.screensaver.WeatherRules
import dev.xgimitv.home.data.Web
import java.util.concurrent.Executor

/** The last weather answer, kept over restarts, and the request that renews it. Called on the main thread. */
class WeatherStore(private val prefs: SharedPreferences, private val gate: NetworkGate, private val web: Executor) {
    var cache: WeatherCache? = prefs.getString(KEY, null)?.let(WeatherCache::decode)
        private set

    /** The last request brought nothing. */
    var failed = false
        private set

    private val main = Handler(Looper.getMainLooper())
    private var retry = Retry()
    private var asking = false

    /** Asks only when `:core` says a refresh is due and the backoff of earlier failures has passed. */
    fun refresh(place: Place?, nowMs: Long) {
        if (place == null || asking || !WeatherRules.due(place, cache, nowMs)) return
        if (!retry.allowed(SystemClock.elapsedRealtime())) return
        asking = true
        web.execute {
            val answer = gate.run(NetFeature.WEATHER) {
                Web.get(OpenMeteo.url(place).value, CAP, timeoutMs = NetworkLimits.STALL_TIMEOUT_MS, httpsOnly = true)
            }
            val weather = answer?.text()?.let(OpenMeteo::parse)
            main.post {
                asking = false
                when {
                    answer == null -> Unit // switched off meanwhile
                    weather == null -> {
                        retry = retry.failed(SystemClock.elapsedRealtime())
                        failed = true
                    }
                    else -> {
                        retry = retry.succeeded()
                        failed = false
                        cache = WeatherCache(place, weather, System.currentTimeMillis())
                            .also { prefs.edit().putString(KEY, it.encode()).apply() }
                    }
                }
            }
        }
    }

    private companion object {
        const val KEY = "weather"
        const val CAP = 16 * 1024
    }
}
