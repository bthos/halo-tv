package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.system.Playback
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Every lyric line here is made up: no real song text goes into the repository.

private val SONG = Song("Some Artist", "A Song & A Half", 200)

/** AC-26: what is sent to LRCLIB. */
class LrclibRequestTest {
    private fun track(artist: String?, title: String?, durationMs: Long?) =
        SessionTrack("app", Playback.PLAYING, title, artist = artist, album = "An Album", durationMs = durationMs)

    @Test
    fun aSongNeedsATitleAndAnArtist() {
        assertEquals(SONG, Song.of(track("Some Artist", "A Song & A Half", 200_400)))
        assertNull(Song.of(track(null, "A Song", 1000)))
        assertNull(Song.of(track("Some Artist", " ", 1000)))
        assertNull(Song.of(track("Some Artist", "A Song", null))!!.durationSec)
        assertNull(Song.of(track("Some Artist", "A Song", 0))!!.durationSec)
    }

    @Test
    fun onlyArtistTitleAndDurationAreSentAndNothingPrints() {
        val url = Lrclib.url(SONG)
        assertEquals("***", url.toString())
        assertEquals("***", SONG.toString())
        assertEquals(
            "https://lrclib.net/api/get?artist_name=Some+Artist&track_name=A+Song+%26+A+Half&duration=200",
            url.value,
        )
        assertEquals(
            "https://lrclib.net/api/get?artist_name=Some+Artist&track_name=A+Song+%26+A+Half",
            Lrclib.url(SONG.copy(durationSec = null)).value,
        )
    }

    private fun answer(synced: String?, plain: String?, instrumental: Boolean = false) =
        """{"id":1,"duration":200,"instrumental":$instrumental,"syncedLyrics":${synced?.let { "\"$it\"" }},"plainLyrics":${plain?.let { "\"$it\"" }}}"""

    @Test
    fun syncedAndPlainTextAreRead() {
        val text = Lrclib.parse(answer("[00:01.00] one\\n[00:02.50] two", "one\\ntwo"), SONG)!!
        assertEquals(listOf(1_000L to "one", 2_500L to "two"), text.synced.map { it.atMs to it.text })
        assertEquals(listOf("one", "two"), text.plain)
        assertEquals("***", text.toString())
    }

    @Test
    fun withoutADurationTheTimingsMayBeOfAnotherVersionSoOnlyPlainTextIsKept() {
        val text = Lrclib.parse(answer("[00:01.00] one\\n[00:02.00] two", null), SONG.copy(durationSec = null))!!
        assertTrue(text.synced.isEmpty())
        assertEquals(listOf("one", "two"), text.plain)
    }

    @Test
    fun noTextIsNoLyrics() {
        assertNull(Lrclib.parse(answer(null, null, instrumental = true), SONG))
        assertNull(Lrclib.parse(answer(null, null), SONG))
        assertNull(Lrclib.parse(answer("", "  "), SONG))
        assertNull(Lrclib.parse("""{"statusCode":404,"name":"TrackNotFound"}""", SONG))
        assertNull(Lrclib.parse("Too many requests", SONG))
    }
}

class LrcTest {
    private fun parse(lrc: String) = Lrc.parse(lrc).map { it.atMs to it.text }

    @Test
    fun timesAreReadSortedAndARepeatedLineAppearsAtEachOfItsTimes() {
        assertEquals(
            listOf(5_000L to "again", 61_230L to "verse", 90_500L to "again"),
            parse("[ar:Someone]\n[01:01.23]verse\n[00:05.00][01:30.500] again\nno time here"),
        )
    }

    @Test
    fun anEmptyLineIsAPause() {
        assertEquals(listOf(1_000L to "a", 3_000L to ""), parse("[00:01.00] a\n[00:03.00]"))
    }

    @Test
    fun theOffsetTagMovesTheLinesEarlier() {
        assertEquals(listOf(9_500L to "a"), parse("[offset:+500]\n[00:10.00] a"))
    }
}

class LyricsPickerTest {
    private val synced = LyricsText(
        listOf(LyricLine(10_000, "first"), LyricLine(20_000, "second"), LyricLine(30_000, "third")),
        listOf("first", "second", "third"),
    )
    private val plain = LyricsText(emptyList(), (1..14).map { "line $it" })

    @Test
    fun theLineFollowsThePosition() {
        fun at(position: Long) = LyricsPicker.view(synced, position, 0)
        assertEquals(LyricsView.Synced(null, "first"), at(0))
        assertEquals(LyricsView.Synced("first", "second"), at(10_000))
        assertEquals(LyricsView.Synced("second", "third"), at(29_999))
        assertEquals(LyricsView.Synced("third", null), at(100_000))
    }

    @Test
    fun aSeekBackGoesBack() {
        assertEquals(LyricsView.Synced("first", "second"), LyricsPicker.view(synced, 12_000, 90_000))
    }

    @Test
    fun withoutAPositionSyncedSongsShowPlainText() {
        assertEquals(LyricsView.Plain(listOf("first", "second", "third")), LyricsPicker.view(synced, null, 0))
    }

    @Test
    fun plainTextIsShownSixLinesAtATimeAndStaysOnTheLastBlock() {
        fun lines(sinceMs: Long) = (LyricsPicker.view(plain, 5_000, sinceMs) as LyricsView.Plain).lines
        assertEquals((1..6).map { "line $it" }, lines(19_999))
        assertEquals((7..12).map { "line $it" }, lines(20_000))
        assertEquals(listOf("line 13", "line 14"), lines(40_000))
        assertEquals(listOf("line 13", "line 14"), lines(600_000))
    }

    @Test
    fun thePositionRunsOnFromTheLastReportAtThePlayersSpeed() {
        val head = Playhead(positionMs = 10_000, updatedAtMs = 1_000, speed = 1.5f)
        assertEquals(13_000, head.at(3_000))
    }
}

/** AC-21, AC-26: the text of the current song only, one request per song. */
class LyricsSlotTest {
    private val slot = LyricsSlot()
    private val other = Song("Some Artist", "Another", 180)
    private val text = LyricsText(emptyList(), listOf("a line"))

    @Test
    fun aSongIsAskedForOnce() {
        assertEquals(SONG, slot.want(SONG, 0))
        assertNull(slot.want(SONG, 1_000))
        slot.found(SONG, text)
        assertEquals(text, slot.text)
        assertNull(slot.want(SONG, 100_000))
    }

    @Test
    fun aSongWithoutLyricsIsNotAskedForAgain() {
        slot.want(SONG, 0)
        slot.found(SONG, null)
        assertNull(slot.want(SONG, 3_600_000))
    }

    @Test
    fun theNextSongDropsTheTextAndALateAnswerForTheLastOne() {
        slot.want(SONG, 0)
        slot.found(SONG, text)
        assertEquals(other, slot.want(other, 5_000))
        assertNull(slot.text)
        slot.found(SONG, text)
        assertNull(slot.text)
    }

    @Test
    fun theEndOfMusicForgetsTheText() {
        slot.want(SONG, 0)
        slot.found(SONG, text)
        assertNull(slot.want(null, 1_000))
        assertNull(slot.text)
    }

    @Test
    fun aFailedRequestIsRepeatedAfterABackoff() {
        slot.want(SONG, 0)
        slot.failed(SONG, 0, retryAfterSec = null)
        assertNull(slot.want(SONG, 29_999))
        assertEquals(SONG, slot.want(SONG, 30_000))
    }

    @Test
    fun theServicesRetryAfterHoldsBackTheNextSongToo() {
        slot.want(SONG, 0)
        slot.failed(SONG, 0, retryAfterSec = 120)
        assertNull(slot.want(other, 119_999))
        assertEquals(other, slot.want(other, 120_000))
    }
}
