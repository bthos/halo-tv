package dev.xgimitv.home.core.playlist

import dev.xgimitv.home.core.text.RuText
import java.time.ZoneId

/**
 * The offered playlists (AC-28). The app ships their addresses only; all are off until the user turns one on, and
 * nothing is requested from a source that is off.
 */
enum class PlaylistSource(val id: String, val title: String, val line: String, val address: String?) {
    TDTCHANNELS("tdt", "TDTChannels", "Эфирные каналы Испании · рекомендуем", "https://www.tdtchannels.com/lists/tv.m3u8"),
    FREE_TV(
        "free",
        "Free-TV",
        "Бесплатные каналы мира · часть не отвечает",
        "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8",
    ),
    IPTV_RU("rus", "iptv-org, русский", "Публичные ссылки · права не проверены", "https://iptv-org.github.io/iptv/languages/rus.m3u"),
    OWN("own", "Свой адрес", "Ссылка на M3U — с телефона или пульта", null),
    ;

    companion object {
        fun addressesToFetch(enabled: Set<PlaylistSource>, own: String?): List<String> =
            entries.filter { it in enabled }.mapNotNull { it.address ?: own }
    }
}

/** A source row of «Добавить каналы» (AC-29). */
sealed interface SourceState {
    /** [removed]: just switched off, the row says so until focus moves. */
    data class Off(val removed: Boolean = false) : SourceState

    data object Loading : SourceState

    data class On(val channels: Int, val fetchedAtMs: Long, val failing: Boolean) : SourceState

    data class Failed(val offline: Boolean) : SourceState
}

sealed interface SourceEvent {
    data object Ok : SourceEvent

    /** A fetch ended: [channels] is null when the source did not answer. */
    data class Loaded(val channels: Int?, val atMs: Long, val offline: Boolean) : SourceEvent

    data object FocusLeft : SourceEvent
}

enum class SourceEffect { FETCH, CANCEL, DROP_CHANNELS }

object SourceRules {
    fun reduce(state: SourceState, event: SourceEvent): Pair<SourceState, SourceEffect?> = when (state) {
        is SourceState.Off -> when (event) {
            SourceEvent.Ok -> SourceState.Loading to SourceEffect.FETCH
            SourceEvent.FocusLeft -> SourceState.Off() to null
            // A fetch that was cancelled can still answer.
            is SourceEvent.Loaded -> state to null
        }
        SourceState.Loading -> when (event) {
            SourceEvent.Ok -> SourceState.Off() to SourceEffect.CANCEL
            is SourceEvent.Loaded -> {
                val n = event.channels
                if (n == null || n == 0) {
                    SourceState.Failed(event.offline) to null
                } else {
                    SourceState.On(n, event.atMs, failing = false) to null
                }
            }
            SourceEvent.FocusLeft -> state to null
        }
        is SourceState.On -> when (event) {
            SourceEvent.Ok -> SourceState.Off(removed = true) to SourceEffect.DROP_CHANNELS
            is SourceEvent.Loaded -> {
                val n = event.channels
                if (n == null || n == 0) state.copy(failing = true) to null else SourceState.On(n, event.atMs, false) to null
            }
            SourceEvent.FocusLeft -> state to null
        }
        is SourceState.Failed -> when (event) {
            SourceEvent.Ok -> SourceState.Loading to SourceEffect.FETCH
            is SourceEvent.Loaded, SourceEvent.FocusLeft -> state to null
        }
    }

    /** What the row says on the right. */
    fun value(state: SourceState, nowMs: Long, zone: ZoneId): String = when (state) {
        is SourceState.Off -> if (state.removed) "выкл · каналы убраны" else "выкл"
        SourceState.Loading -> "загружаю…"
        is SourceState.On ->
            if (state.failing) {
                "вкл · список от ${RuText.asOf(state.fetchedAtMs, nowMs, zone)}"
            } else {
                "вкл · ${RuText.count(state.channels, "канал", "канала", "каналов")}"
            }
        is SourceState.Failed -> if (state.offline) "выкл · нет сети" else "выкл · не отвечает"
    }
}
