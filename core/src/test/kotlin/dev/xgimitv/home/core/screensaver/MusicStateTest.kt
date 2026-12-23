package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.TestTime.MIN
import dev.xgimitv.home.core.TestTime.SEC
import dev.xgimitv.home.core.system.Playback
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AC-23: which media session is the music, and when Music mode begins and ends. */
class MusicStateTest {
    private val spotify = "com.spotify.tv.android"

    private fun track(playback: Playback = Playback.PLAYING, title: String? = "Cinema Paradiso", pkg: String = spotify) =
        SessionTrack(pkg, playback, title, artist = "Ennio Morricone")

    private val playing = MusicState().reduce(listOf(track()), 10 * SEC)

    @Test
    fun theFirstPlayingSessionWithATitleIsTheMusic() {
        val state = MusicState().reduce(
            listOf(
                track(Playback.OTHER, pkg = "com.android.bluetooth"),
                track(title = "  "),
                track(Playback.PAUSED, title = "Paused"),
                track(title = "Second"),
                track(title = "Third"),
            ),
            SEC,
        )
        assertEquals("Second", state.track?.title)
        assertTrue(state.active(SEC))
    }

    @Test
    fun noTitleIsNoMusic() {
        val state = MusicState().reduce(listOf(track(title = null)), SEC)
        assertNull(state.track)
        assertFalse(state.active(SEC))
    }

    @Test
    fun aPausedSessionThatNeverPlayedIsNoMusic() {
        assertNull(MusicState().reduce(listOf(track(Playback.PAUSED)), SEC).track)
    }

    @Test
    fun musicModeEndsTwoMinutesAfterAPause() {
        val paused = playing.reduce(listOf(track(Playback.PAUSED)), MIN)
        assertTrue(paused.paused)
        val still = paused.reduce(listOf(track(Playback.PAUSED)), MIN + 2 * MIN - SEC)
        assertEquals("Cinema Paradiso", still.track?.title)
        assertTrue(still.active(3 * MIN - SEC))
        assertFalse(still.active(3 * MIN))
        assertNull(still.reduce(listOf(track(Playback.PAUSED)), 3 * MIN).track)
    }

    @Test
    fun aSessionThatDisappearsCountsAsStopped() {
        val gone = playing.reduce(emptyList(), MIN)
        assertEquals("Cinema Paradiso", gone.track?.title)
        assertTrue(gone.paused)
        assertNull(gone.reduce(emptyList(), 3 * MIN).track)
    }

    @Test
    fun aNewTrackOrAShortPauseKeepsWhenMusicModeBegan() {
        val next = playing.reduce(listOf(track(title = "Love Theme")), MIN)
        assertEquals(10 * SEC, next.sinceMs)
        val resumed = next.reduce(listOf(track(Playback.PAUSED)), 2 * MIN).reduce(listOf(track()), 3 * MIN)
        assertEquals(10 * SEC, resumed.sinceMs)
        assertFalse(resumed.paused)
    }

    @Test
    fun musicThatStartsAgainAfterTheModeEndedIsANewRun() {
        val later = playing.reduce(listOf(track(Playback.PAUSED)), MIN).reduce(listOf(track()), 10 * MIN)
        assertEquals(10 * MIN, later.sinceMs)
    }

    @Test
    fun theCoverComesFromTheMetadataAndFromALinkOnlyWhenAllowed() {
        val link = "https://i.scdn.co/image/abc"
        val both = track().copy(hasArt = true, artUri = link)
        val onlyLink = track().copy(artUri = link)
        assertEquals(CoverArt.Metadata, CoverArt.of(both, linksAllowed = true))
        assertEquals(CoverArt.Metadata, CoverArt.of(both, linksAllowed = false))
        assertEquals(CoverArt.Link(link), CoverArt.of(onlyLink, linksAllowed = true))
        assertEquals(CoverArt.None, CoverArt.of(onlyLink, linksAllowed = false))
        assertEquals(CoverArt.None, CoverArt.of(track(), linksAllowed = true))
    }
}
