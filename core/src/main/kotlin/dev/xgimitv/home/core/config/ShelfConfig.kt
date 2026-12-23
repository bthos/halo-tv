package dev.xgimitv.home.core.config

import dev.xgimitv.home.core.rtve.RtveRows
import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The `shelf` block. The owner's pushed `config.json` and the app's private file share this shape; the private one
 * holds what was entered on the TV. [token] and [playlist] do not print.
 */
data class ShelfConfig(
    val token: Secret? = null,
    val language: String = "ru-RU",
    val region: String = "ES",
    /** TMDB provider name to package, as the owner lists them; they add to [DEFAULT_PROVIDERS] and override them. */
    val providers: Map<String, String> = emptyMap(),
    val playlist: Secret? = null,
    val rtveEnabled: Boolean = true,
    val rtveChannels: List<String> = DEFAULT_CHANNELS,
    val rtveRows: List<String> = RtveRows.DEFAULT_PATTERNS,
) {
    companion object {
        val DEFAULT_CHANNELS = listOf("tv1", "la2", "24h", "dep", "clan")

        /** The Android TV packages of common services. */
        val DEFAULT_PROVIDERS = mapOf(
            "Netflix" to "com.netflix.ninja",
            "Plex" to "com.plexapp.android",
            "YouTube" to "com.google.android.youtube.tv",
            "Amazon Prime Video" to "com.amazon.amazonvideo.livingroom",
            "Disney Plus" to "com.disney.disneyplus",
            "Pluto TV" to "tv.pluto.android",
        )

        /** What was entered on the TV wins over the pushed file, for the key and the own playlist only. */
        fun merge(pushed: ShelfConfig, private: ShelfConfig): ShelfConfig =
            pushed.copy(token = private.token ?: pushed.token, playlist = private.playlist ?: pushed.playlist)

        /** The whole private file. */
        fun encodePrivate(token: Secret?, playlist: Secret?): String = buildJsonObject {
            put("schema", ConfigParser.SCHEMA)
            putJsonObject("shelf") {
                token?.let { put("token", it.value) }
                playlist?.let { put("playlist", it.value) }
            }
        }.toString()
    }
}
