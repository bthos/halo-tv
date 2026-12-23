package dev.xgimitv.home.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress

class Network(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    fun online(): Boolean {
        val active = manager.activeNetwork ?: return false
        return manager.getNetworkCapabilities(active)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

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
