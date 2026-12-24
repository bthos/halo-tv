package dev.xgimitv.home.core.playlist

import dev.xgimitv.home.core.home.Spot
import java.security.MessageDigest
import kotlin.math.abs

/**
 * A channel has no id: it is named by group, name and a digest of its address, so that no address is stored (AC-24).
 * Only entries of that group and name are hashed; a playlist has thousands.
 */
object ChannelKey {
    fun of(channel: Channel): String = "${channel.group}\n${channel.name}\n${digest(channel.url)}"

    /**
     * The entry [spot] names; with another address (they rotate), the one of that group and name nearest to where it
     * was; null when there is none.
     */
    fun find(channels: List<Channel>, spot: Spot): Int? {
        val parts = spot.id?.split('\n') ?: return null
        if (parts.size != 3) return null
        val (group, name, address) = parts
        var exact: Int? = null
        var near: Int? = null
        channels.forEachIndexed { index, channel ->
            if (channel.group != group || channel.name != name) return@forEachIndexed
            if (near == null || abs(index - spot.index) < abs(near!! - spot.index)) near = index
            if (digest(channel.url) == address && (exact == null || abs(index - spot.index) < abs(exact!! - spot.index))) exact = index
        }
        return exact ?: near
    }

    private fun digest(address: String): String =
        MessageDigest.getInstance("SHA-256").digest(address.toByteArray()).joinToString("") { "%02x".format(it) }
}
