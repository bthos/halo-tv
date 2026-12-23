package dev.xgimitv.home.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import dev.xgimitv.home.core.system.NetworkState
import dev.xgimitv.home.core.system.Reconnect
import java.net.Inet4Address
import java.net.InetAddress

class Network(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private var watcher: ConnectivityManager.NetworkCallback? = null

    fun online(): Boolean {
        val active = manager.activeNetwork ?: return false
        return manager.getNetworkCapabilities(active)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    /** Calls [onBack] on the main thread each time the network appears or is confirmed, until [unwatch]. */
    fun watch(onBack: () -> Unit) {
        unwatch()
        var state = state(manager.activeNetwork?.let(manager::getNetworkCapabilities))
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: android.net.Network, capabilities: NetworkCapabilities) {
                val next = state(capabilities)
                val back = Reconnect.refresh(state, next)
                state = next
                if (back) onBack()
            }

            override fun onLost(network: android.net.Network) {
                state = state(null)
            }
        }
        manager.registerDefaultNetworkCallback(callback, Handler(Looper.getMainLooper()))
        watcher = callback
    }

    fun unwatch() {
        watcher?.let(manager::unregisterNetworkCallback)
        watcher = null
    }

    private fun state(capabilities: NetworkCapabilities?) = NetworkState(
        internet = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
        validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
    )

    /** The private IPv4 address on Wi-Fi or Ethernet, where a phone at home can reach the TV; null without one. */
    fun lanAddress(): InetAddress? {
        @Suppress("DEPRECATION") // allNetworks has no synchronous replacement
        val networks = listOfNotNull(manager.activeNetwork) + manager.allNetworks
        for (network in networks) {
            val capabilities = manager.getNetworkCapabilities(network) ?: continue
            val lan = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            if (!lan || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            val address = manager.getLinkProperties(network)?.linkAddresses
                ?.map { it.address }
                ?.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            if (address != null) return address
        }
        return null
    }
}
