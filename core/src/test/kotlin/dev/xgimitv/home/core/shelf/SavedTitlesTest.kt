package dev.xgimitv.home.core.shelf

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.DAY
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** media-shelf AC-4, AC-5, AC-30 (launch records) and TMDB's six-month cache limit (DD-001). */
class SavedTitlesTest {
    private val now = TestTime.EVENING
    private val plex = "com.plexapp.android"

    private fun film(id: Int) = ShelfTitle(TitleSource.TMDB, "$id", TitleKind.FILM, "Фильм $id")

    @Test
    fun watchlistIsNewestFirstAndRemovable() {
        var list = Watchlist.add(emptyList(), film(1), now)
        list = Watchlist.add(list, film(2), now + 1)
        assertEquals(listOf("tmdb:movie:2", "tmdb:movie:1"), list.map { it.title.key })

        assertEquals(list, Watchlist.add(list, film(1), now + 2), "adding again keeps the time it was first added")
        assertEquals(listOf("tmdb:movie:2"), Watchlist.remove(list, "tmdb:movie:1").map { it.title.key })
        assertEquals(list, Watchlist.remove(list, "tmdb:movie:9"))
    }

    @Test
    fun continueKeepsTenOnePerTitleWithItsApp() {
        var list = emptyList<SavedTitle>()
        for (i in 1..12) list = ContinueList.record(list, film(i), plex, now + i)
        assertEquals((12 downTo 3).map { "tmdb:movie:$it" }, list.map { it.title.key })

        list = ContinueList.record(list, film(5), "org.xbmc.kodi", now + 100)
        assertEquals(10, list.size)
        assertEquals("tmdb:movie:5", list.first().title.key)
        assertEquals("org.xbmc.kodi", list.first().openedWith)
        assertEquals(now + 100, list.first().atMs)
        assertEquals(1, list.count { it.title.key == "tmdb:movie:5" })
    }

    @Test
    fun listsSurviveARoundTrip() {
        val rtve = ShelfTitle(
            TitleSource.RTVE, "49552", TitleKind.SERIES, "Isabel", posterUrl = "https://img.rtve.es/i.jpg",
            seasons = 3, ageLabel = "12+", genres = listOf("Series", "Histórica"), expiring = true,
        )
        val list = listOf(
            SavedTitle(rtve, now, openedWith = "rtve.tablet.android"),
            SavedTitle(film(1).copy(year = 2010, rating = 8.4), now - DAY, fetchedAtMs = now),
        )
        val text = SavedTitles.encode(list)
        assertEquals(list, SavedTitles.decode(text))
        assertEquals(list, SavedTitles.decode("[{}," + text.trim().removePrefix("[")), "one bad entry must not lose the list")
        assertEquals(emptyList(), SavedTitles.decode("not json"))
    }

    @Test
    fun oldTmdbMetadataIsPurgedButTheEntryStays() {
        val full = film(1).copy(year = 2010, posterUrl = "https://image.tmdb.org/t/p/w342/a.jpg", rating = 8.4)
        val old = SavedTitle(full, now - 200 * DAY, fetchedAtMs = now - 184 * DAY)
        val recent = SavedTitle(film(2), now - 200 * DAY, fetchedAtMs = now - 182 * DAY)
        val rtve = SavedTitle(ShelfTitle(TitleSource.RTVE, "7", TitleKind.PROGRAMME, "Cine"), now - 300 * DAY)

        val purged = SavedTitles.purge(listOf(old, recent, rtve), now)
        assertEquals("tmdb:movie:1", purged[0].title.key)
        assertEquals("", purged[0].title.name)
        assertNull(purged[0].title.posterUrl)
        assertNull(purged[0].title.year)
        assertNull(purged[0].title.rating)
        assertEquals(recent, purged[1])
        assertEquals(rtve, purged[2])
    }

    @Test
    fun channelLaunchesAreRecorded() {
        val launch = ChannelLaunch("1688877", "La 1", now)
        val stale = ChannelLaunch("1688885", "La 2", now - 31 * DAY)
        assertEquals(listOf(launch), ChannelHistory.record(listOf(stale), launch, enabled = true, nowMs = now))
        assertEquals(listOf(stale), ChannelHistory.record(listOf(stale), launch, enabled = false, nowMs = now))
    }
}
