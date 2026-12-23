package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.DAY
import dev.xgimitv.home.core.TestTime.HOUR
import dev.xgimitv.home.core.TestTime.MIN
import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.shelf.SavedTitle
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.TitleKind
import dev.xgimitv.home.core.shelf.TitleSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** AC-12: what was open before, from launch history and the shelf's Continue list. */
class ContextPickerTest {
    private val now = TestTime.EVENING
    private val plex = "com.plexapp.android"
    private val kodi = "org.xbmc.kodi"
    private val installed = mapOf(plex to "Plex", kodi to "Kodi")

    private val dune = ShelfTitle(TitleSource.TMDB, "438631", TitleKind.FILM, "Дюна")

    private fun opened(title: ShelfTitle = dune, ago: Long = HOUR, pkg: String = plex, fetchedAgo: Long = ago) =
        SavedTitle(title, now - ago, pkg, now - fetchedAgo)

    private fun pick(
        events: List<LaunchEvent> = emptyList(),
        continued: List<SavedTitle> = emptyList(),
        excluded: Set<String> = emptySet(),
        backdrops: Set<String> = setOf(dune.key),
        enabled: Boolean = true,
    ) = ContextPicker.pick(now, events, continued, installed, excluded, backdrops, enabled)

    @Test
    fun aTitleWithACachedBackdropIsThePick() {
        val p = pick(events = listOf(LaunchEvent(plex, now - HOUR)), continued = listOf(opened()))!!
        assertEquals(dune, p.title)
        assertEquals("Plex", p.appName)
        assertEquals(now - HOUR, p.atMs)
    }

    @Test
    fun withoutABackdropOnlyTheAppIsKnown() {
        val p = pick(events = listOf(LaunchEvent(plex, now - HOUR)), continued = listOf(opened()), backdrops = emptySet())!!
        assertNull(p.title)
        assertEquals(plex, p.packageName)
        assertEquals("Plex", p.appName)
    }

    @Test
    fun anotherAppOpenedAfterTheTitleWins() {
        val p = pick(events = listOf(LaunchEvent(kodi, now - 10 * MIN)), continued = listOf(opened()))!!
        assertNull(p.title)
        assertEquals("Kodi", p.appName)
    }

    @Test
    fun reopeningTheSameAppKeepsItsTitle() {
        val p = pick(events = listOf(LaunchEvent(plex, now - 10 * MIN)), continued = listOf(opened()))!!
        assertEquals(dune, p.title)
    }

    @Test
    fun anythingOlderThanSixHoursIsForgotten() {
        assertNull(pick(events = listOf(LaunchEvent(plex, now - 6 * HOUR - MIN)), continued = listOf(opened(ago = 7 * HOUR))))
        assertEquals(plex, pick(events = listOf(LaunchEvent(plex, now - 6 * HOUR + MIN)))?.packageName)
    }

    @Test
    fun hiddenAndRemovedAppsAreNotNamed() {
        val events = listOf(LaunchEvent("gone.app", now - MIN), LaunchEvent(kodi, now - 2 * MIN), LaunchEvent(plex, now - HOUR))
        assertEquals(plex, pick(events = events, excluded = setOf(kodi))?.packageName)
        assertNull(pick(continued = listOf(opened()), excluded = setOf(plex)))
    }

    @Test
    fun tmdbArtOlderThanSixMonthsIsNotShown() {
        assertNull(pick(continued = listOf(opened(fetchedAgo = 200 * DAY))))
    }

    @Test
    fun suggestionsOffMeansNoContext() {
        assertNull(pick(events = listOf(LaunchEvent(plex, now - HOUR)), continued = listOf(opened()), enabled = false))
    }
}
