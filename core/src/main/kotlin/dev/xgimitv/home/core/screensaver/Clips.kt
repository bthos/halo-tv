package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * A scene clip the APK lists. [url] is null while the clip is not published. The address may point anywhere, so it is
 * a [Secret]: it never reaches a log.
 */
data class Clip(val scene: SceneId, val url: Secret?, val bytes: Long, val sha256: String) {
    /** Named after the content, so a new APK with a new clip downloads it and drops the old one. */
    val fileName: String = "$sha256.mp4"

    val partName: String = "$sha256.part"
}

data class ParsedClips(val clips: List<Clip>, val warnings: List<String>)

/** `assets/saver/clips.json`. */
object ClipManifestParser {
    private val SHA256 = Regex("[0-9a-f]{64}")

    fun parse(json: String): ParsedClips {
        val root = try {
            Json.parseToJsonElement(json) as? JsonObject
        } catch (e: SerializationException) {
            null
        }
        val list = root?.get("clips") as? JsonArray
        if (list == null || (root["schema"] as? JsonPrimitive)?.intOrNull != 1) {
            return ParsedClips(emptyList(), listOf("the clip list is not a schema 1 manifest"))
        }
        val warnings = mutableListOf<String>()
        val clips = list.mapIndexedNotNull { index, element ->
            clip(element) ?: null.also { warnings += "clip $index is not usable; skipped" }
        }
        return ParsedClips(clips, warnings)
    }

    private fun clip(element: JsonElement): Clip? {
        val obj = element as? JsonObject ?: return null
        fun text(key: String) = (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val scene = when (text("scene")) {
            "fire" -> SceneId.FIRE
            "soft_light" -> SceneId.SOFT_LIGHT
            else -> return null
        }
        val url = if ("url" in obj) text("url")?.takeIf { it.startsWith("https://") } ?: return null else null
        val bytes = (obj["bytes"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 } ?: return null
        val sha256 = text("sha256")?.lowercase()?.takeIf(SHA256::matches) ?: return null
        return Clip(scene, url?.let(::Secret), bytes, sha256)
    }
}

object ClipCheck {
    fun matches(clip: Clip, bytes: Long, sha256: String): Boolean =
        bytes == clip.bytes && sha256.equals(clip.sha256, ignoreCase = true)
}

enum class ClipState { READY, DOWNLOADING, WAITING_NETWORK, DOWNLOAD_OFF, NO_SPACE, NO_SOURCE, BROKEN }

/**
 * Clips whose file did not decode. Such a file is fetched again once; after a second failure it is left alone until
 * the app is updated.
 */
data class DecodeFailures(private val entries: Map<String, Pair<Int, Int>> = emptyMap()) {
    fun record(sha256: String, appVersion: Int): DecodeFailures =
        DecodeFailures(entries + (sha256 to (appVersion to count(sha256, appVersion) + 1)))

    fun broken(sha256: String, appVersion: Int): Boolean = count(sha256, appVersion) > 1

    private fun count(sha256: String, appVersion: Int): Int =
        entries[sha256]?.takeIf { it.first == appVersion }?.second ?: 0

    fun encode(): String = entries.entries.joinToString(";") { "${it.key}:${it.value.first}:${it.value.second}" }

    companion object {
        fun decode(text: String): DecodeFailures = DecodeFailures(
            text.split(';').mapNotNull { entry ->
                val parts = entry.split(':')
                val version = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
                val count = parts.getOrNull(2)?.toIntOrNull() ?: return@mapNotNull null
                parts[0] to (version to count)
            }.toMap(),
        )
    }
}

/** [download] in order; [delete] are file names to remove first; [ready] are the scenes that have their clip. */
data class ClipPlan(
    val download: List<Clip>,
    val delete: Set<String>,
    val states: Map<SceneId, ClipState>,
    val ready: Set<SceneId>,
)

object ClipPlanner {
    /** What must stay free after a download. */
    const val FREE_FLOOR_BYTES = 200L * 1024 * 1024

    /**
     * [files] maps the names in the clip directory to their sizes. A file takes its clip's name only after its hash
     * was checked, so a name and size that match are enough here. [allowed] is what the switches say.
     */
    fun plan(
        clips: List<Clip>,
        files: Map<String, Long>,
        freeBytes: Long,
        allowed: Boolean,
        online: Boolean,
        failures: DecodeFailures,
        appVersion: Int,
    ): ClipPlan {
        val download = ArrayList<Clip>()
        val states = LinkedHashMap<SceneId, ClipState>()
        val kept = HashSet<String>()
        var free = freeBytes
        for (clip in clips) {
            val broken = failures.broken(clip.sha256, appVersion)
            states[clip.scene] = when {
                broken -> ClipState.BROKEN
                files[clip.fileName] == clip.bytes -> ClipState.READY.also { kept += clip.fileName }
                clip.url == null -> ClipState.NO_SOURCE
                !allowed -> ClipState.DOWNLOAD_OFF
                !online -> ClipState.WAITING_NETWORK
                free - clip.bytes < FREE_FLOOR_BYTES -> ClipState.NO_SPACE
                else -> {
                    free -= clip.bytes
                    download += clip
                    ClipState.DOWNLOADING
                }
            }
        }
        return ClipPlan(download, files.keys - kept, states, states.filterValues { it == ClipState.READY }.keys)
    }
}
