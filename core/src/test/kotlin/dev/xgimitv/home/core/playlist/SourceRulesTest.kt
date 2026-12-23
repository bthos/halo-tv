package dev.xgimitv.home.core.playlist

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.HOUR
import dev.xgimitv.home.core.TestTime.UTC
import kotlin.test.Test
import kotlin.test.assertEquals

/** media-shelf AC-28, AC-29: offered sources, all off, one OK each. */
class SourceRulesTest {
    private val at = TestTime.utc(2026, 12, 19, 18, 0)

    private fun loaded(n: Int?, atMs: Long = at, offline: Boolean = false) = SourceEvent.Loaded(n, atMs, offline)

    private fun step(state: SourceState, event: SourceEvent) = SourceRules.reduce(state, event)

    @Test
    fun theOfferedSourcesInOrder() {
        assertEquals(
            listOf(PlaylistSource.TDTCHANNELS, PlaylistSource.FREE_TV, PlaylistSource.IPTV_RU, PlaylistSource.OWN),
            PlaylistSource.entries.toList(),
        )
        assertEquals(
            listOf(
                "https://www.tdtchannels.com/lists/tv.m3u8",
                "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8",
                "https://iptv-org.github.io/iptv/languages/rus.m3u",
                null,
            ),
            PlaylistSource.entries.map { it.address },
        )
        assertEquals(listOf("TDTChannels", "Free-TV", "iptv-org, русский", "Свой адрес"), PlaylistSource.entries.map { it.title })
        assertEquals(
            listOf(
                "Эфирные каналы Испании · рекомендуем",
                "Бесплатные каналы мира · часть не отвечает",
                "Публичные ссылки · права не проверены",
                "Ссылка на M3U — с телефона или пульта",
            ),
            PlaylistSource.entries.map { it.line },
        )
    }

    @Test
    fun nothingIsFetchedForASourceThatIsOff() {
        val own = "http://own/list.m3u"
        assertEquals(emptyList(), PlaylistSource.addressesToFetch(emptySet(), own))
        assertEquals(listOf(PlaylistSource.FREE_TV.address), PlaylistSource.addressesToFetch(setOf(PlaylistSource.FREE_TV), own))
        assertEquals(listOf(own), PlaylistSource.addressesToFetch(setOf(PlaylistSource.OWN), own))
        assertEquals(emptyList(), PlaylistSource.addressesToFetch(setOf(PlaylistSource.OWN), null))
    }

    @Test
    fun oneOkOnOneOkOff() {
        assertEquals(SourceState.Loading to SourceEffect.FETCH, step(SourceState.Off(), SourceEvent.Ok))
        assertEquals(SourceState.On(575, at, failing = false) to null, step(SourceState.Loading, loaded(575)))
        assertEquals(
            SourceState.Off(removed = true) to SourceEffect.DROP_CHANNELS,
            step(SourceState.On(575, at, failing = false), SourceEvent.Ok),
        )
        assertEquals(SourceState.Loading to SourceEffect.FETCH, step(SourceState.Off(removed = true), SourceEvent.Ok))
        assertEquals(SourceState.Off() to null, step(SourceState.Off(removed = true), SourceEvent.FocusLeft))
    }

    @Test
    fun loadingCanBeCancelled() {
        assertEquals(SourceState.Off() to SourceEffect.CANCEL, step(SourceState.Loading, SourceEvent.Ok))
        assertEquals(SourceState.Off() to null, step(SourceState.Off(), loaded(575)), "a late answer turns nothing on")
    }

    @Test
    fun aFailedTurnOnStaysOff() {
        assertEquals(SourceState.Failed(offline = false) to null, step(SourceState.Loading, loaded(null)))
        assertEquals(SourceState.Failed(offline = false) to null, step(SourceState.Loading, loaded(0)), "not a playlist")
        assertEquals(SourceState.Failed(offline = true) to null, step(SourceState.Loading, loaded(null, offline = true)))
        assertEquals(SourceState.Loading to SourceEffect.FETCH, step(SourceState.Failed(offline = false), SourceEvent.Ok))
    }

    @Test
    fun aFailedRefreshKeepsChannels() {
        val on = SourceState.On(575, at, failing = false)
        val failed = SourceState.On(575, at, failing = true)
        assertEquals(failed to null, step(on, loaded(null, at + 6 * HOUR)))
        assertEquals(failed to null, step(on, loaded(0, at + 6 * HOUR)))
        assertEquals(SourceState.On(580, at + 12 * HOUR, failing = false) to null, step(failed, loaded(580, at + 12 * HOUR)))
    }

    @Test
    fun rowValuesSayTheState() {
        fun value(state: SourceState) = SourceRules.value(state, at + HOUR, UTC)
        assertEquals("выкл", value(SourceState.Off()))
        assertEquals("выкл · каналы убраны", value(SourceState.Off(removed = true)))
        assertEquals("загружаю…", value(SourceState.Loading))
        assertEquals("вкл · 575 каналов", value(SourceState.On(575, at, failing = false)))
        assertEquals("вкл · список от 18:00", value(SourceState.On(575, at, failing = true)))
        assertEquals("выкл · не отвечает", value(SourceState.Failed(offline = false)))
        assertEquals("выкл · нет сети", value(SourceState.Failed(offline = true)))
    }
}
