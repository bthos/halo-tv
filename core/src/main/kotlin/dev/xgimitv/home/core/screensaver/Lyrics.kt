package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.setup.UrlText
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a song is asked for by: the three values AC-26 allows to leave the device. It does not print. */
data class Song(val artist: String, val title: String, val durationSec: Int?) {
    override fun toString(): String = "***"

    companion object {
        fun of(track: SessionTrack): Song? {
            val artist = track.artist?.takeIf(String::isNotBlank) ?: return null
            val title = track.title?.takeIf(String::isNotBlank) ?: return null
            val seconds = track.durationMs?.let { ((it + 500) / 1000).toInt() }?.takeIf { it > 0 }
            return Song(artist, title, seconds)
        }
    }
}

class LyricLine(val atMs: Long, val text: String)

/** The text of one song, held in memory only (AC-21). It does not print. */
class LyricsText(val synced: List<LyricLine>, val plain: List<String>) {
    override fun toString(): String = "***"
}

/** https://lrclib.net/docs, `/api/get`: the service matches the duration to within 2 s. */
object Lrclib {
    fun url(song: Song): Secret {
        fun encode(text: String) = UrlText.encode(text).replace("%20", "+")
        val duration = song.durationSec?.let { "&duration=$it" }.orEmpty()
        return Secret(
            "https://lrclib.net/api/get?artist_name=${encode(song.artist)}&track_name=${encode(song.title)}$duration",
        )
    }

    /** Null when the answer holds no text. Without a duration the timings may be another version's: plain only. */
    fun parse(body: String, song: Song): LyricsText? {
        val obj = try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (e: SerializationException) {
            null
        } ?: return null
        fun string(key: String) = (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val timed = string("syncedLyrics")?.let(Lrc::parse).orEmpty()
        val written = string("plainLyrics")?.lineSequence()?.map(String::trim)?.filter(String::isNotEmpty)?.toList().orEmpty()
        val plain = written.ifEmpty { timed.map(LyricLine::text).filter(String::isNotEmpty) }
        val synced = if (song.durationSec != null) timed else emptyList()
        return if (synced.isEmpty() && plain.isEmpty()) null else LyricsText(synced, plain)
    }
}

/** The LRC format: `[mm:ss.xx]` before a line, several for a line that repeats; `[offset:±ms]` moves them all. */
object Lrc {
    private val TIME = Regex("""\[(\d{1,3}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
    private val OFFSET = Regex("""\[offset:\s*([+-]?\d{1,7})]""")

    fun parse(text: String): List<LyricLine> {
        val offset = OFFSET.find(text)?.groupValues?.get(1)?.toLong() ?: 0L
        val lines = ArrayList<LyricLine>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            var end = 0
            var times = TIME.matchAt(line, 0)
            val at = ArrayList<Long>(1)
            while (times != null) {
                val (minutes, seconds, fraction) = times.destructured
                at += minutes.toLong() * 60_000 + seconds.toLong() * 1000 + fraction.padEnd(3, '0').toLong()
                end = times.range.last + 1
                times = TIME.matchAt(line, end)
            }
            if (at.isEmpty()) continue
            val words = line.substring(end).trim()
            for (time in at) lines += LyricLine((time - offset).coerceAtLeast(0), words)
        }
        lines.sortBy(LyricLine::atMs)
        return lines
    }
}

/** A position as the player last reported it, on the clock it reported it on. */
data class Playhead(val positionMs: Long, val updatedAtMs: Long, val speed: Float) {
    fun at(nowMs: Long): Long = (positionMs + ((nowMs - updatedAtMs) * speed.toDouble()).toLong()).coerceAtLeast(0)
}

sealed interface LyricsView {
    /** [current] is null before the first line. */
    data class Synced(val current: String?, val next: String?) : LyricsView

    data class Plain(val lines: List<String>) : LyricsView
}

object LyricsPicker {
    private const val BLOCK_LINES = 6
    private const val BLOCK_MS = 20_000L

    /** [positionMs] null is no position: plain text, moved on by [sinceSongMs]. */
    fun view(text: LyricsText, positionMs: Long?, sinceSongMs: Long): LyricsView? {
        val synced = text.synced
        if (synced.isNotEmpty() && positionMs != null) {
            val found = synced.binarySearch { if (it.atMs <= positionMs) -1 else 1 }
            val next = -found - 1
            return LyricsView.Synced(synced.getOrNull(next - 1)?.text, synced.getOrNull(next)?.text)
        }
        val plain = text.plain
        if (plain.isEmpty()) return null
        val block = minOf(sinceSongMs.coerceAtLeast(0) / BLOCK_MS, ((plain.size - 1) / BLOCK_LINES).toLong()).toInt()
        val from = block * BLOCK_LINES
        return LyricsView.Plain(plain.subList(from, minOf(from + BLOCK_LINES, plain.size)))
    }
}

/**
 * The text of the current song and no other, one request per song. After a failure the next request waits out the
 * backoff; a `Retry-After` of the service holds it for any song.
 */
class LyricsSlot {
    var text: LyricsText? = null
        private set

    private var song: Song? = null
    private var asked = false
    private var retry = Retry()
    private var holdUntilMs = 0L

    /** The song to ask for now, or null. A null [next] forgets the text. */
    fun want(next: Song?, nowMs: Long): Song? {
        if (next != song) {
            song = next
            text = null
            asked = false
        }
        if (next == null || asked || nowMs < holdUntilMs || !retry.allowed(nowMs)) return null
        asked = true
        return next
    }

    /** The service answered; [found] null is a song without lyrics. */
    fun found(of: Song, found: LyricsText?) {
        retry = retry.succeeded()
        if (of == song) text = found
    }

    fun failed(of: Song, nowMs: Long, retryAfterSec: Int?) {
        retry = retry.failed(nowMs)
        if (retryAfterSec != null) holdUntilMs = nowMs + retryAfterSec * 1000L
        if (of == song) asked = false
    }
}
