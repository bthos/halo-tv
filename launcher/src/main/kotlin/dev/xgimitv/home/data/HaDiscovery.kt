package dev.xgimitv.home.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import dev.xgimitv.home.core.ha.AddressResult
import dev.xgimitv.home.core.ha.HaAddress

/** Looks for Home Assistant on the network while the setup screen is open; the first one found is offered. */
class HaDiscovery(context: Context, private val onFound: (String) -> Unit) {
    private val manager = context.getSystemService(NsdManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var listener: NsdManager.DiscoveryListener? = null

    /** One resolve at a time is all NsdManager takes. */
    @Volatile
    private var resolving = false

    fun start() {
        if (listener != null) return
        val next = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) {
                if (resolving) return
                resolving = true
                resolve(service)
            }

            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
        }
        listener = next
        manager.discoverServices("_home-assistant._tcp", NsdManager.PROTOCOL_DNS_SD, next)
    }

    fun stop() {
        val active = listener ?: return
        listener = null
        try {
            manager.stopServiceDiscovery(active)
        } catch (e: IllegalArgumentException) {
            // It never started.
        }
    }

    @Suppress("DEPRECATION") // the callback that replaces resolveService starts at API 34
    private fun resolve(service: NsdServiceInfo) {
        manager.resolveService(
            service,
            object : NsdManager.ResolveListener {
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val address = address(info)
                    if (address == null) {
                        resolving = false
                    } else {
                        main.post { if (listener != null) onFound(address) }
                    }
                }

                override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                    resolving = false
                }
            },
        )
    }

    /** What HA says its address at home is, else the host and port it answered from; only what may be typed. */
    private fun address(info: NsdServiceInfo): String? {
        val said = info.attributes["internal_url"]?.toString(Charsets.UTF_8).orEmpty()
        val host = info.host?.hostAddress?.takeIf { ':' !in it }
        val candidates = listOfNotNull(said.takeIf { it.isNotEmpty() }, host?.let { "http://$it:${info.port}" })
        return candidates.firstNotNullOfOrNull { (HaAddress.parse(it) as? AddressResult.Accepted)?.base }
    }
}
