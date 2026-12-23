package dev.xgimitv.home.core.shelf

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ambient-screensaver AC-12: the shelf keeps the backdrop of what is in «Продолжить», within TMDB's six months. */
class BackdropsTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day
    private val art = "https://image.tmdb.org/t/p/w1280/b.jpg"

    private fun film(id: Int, backdrop: String? = art) =
        ShelfTitle(TitleSource.TMDB, "$id", TitleKind.FILM, "Фильм $id", backdropUrl = backdrop)

    private fun saved(id: Int, ageDays: Int = 0, backdrop: String? = art) =
        SavedTitle(film(id, backdrop), atMs = now, openedWith = "com.plexapp.android", fetchedAtMs = now - ageDays * day)

    private fun name(id: Int) = Backdrops.fileName(film(id).key)

    @Test
    fun theParserReadsTheBackdropAtNoMoreThanFullHd() {
        val titles = assertNotNull(
            TmdbParser.titles(
                """{"results":[{"id":1,"media_type":"movie","title":"А","backdrop_path":"/b.jpg"},
                   {"id":2,"media_type":"movie","title":"Б","backdrop_path":null},
                   {"id":3,"media_type":"movie","title":"В","backdrop_path":"evil.example/x.jpg"}]}""",
            ),
        )
        assertEquals(listOf(art, null, null), titles.map { it.backdropUrl })
    }

    @Test
    fun theAddressSurvivesTheContinueListAndOldListsStillLoad() {
        val list = listOf(saved(1))
        assertEquals(list, SavedTitles.decode(SavedTitles.encode(list)))
        val old = """[{"title":{"source":"TMDB","id":"1","kind":"FILM","name":"А"},"atMs":5}]"""
        assertNull(SavedTitles.decode(old).single().title.backdropUrl)
    }

    @Test
    fun thePurgeDropsTheAddressWithTheRestOfTheMetadata() {
        assertNull(SavedTitles.purge(listOf(saved(1, ageDays = 200)), now).single().title.backdropUrl)
    }

    @Test
    fun aFileNameIsSafeAndOnePerTitle() {
        assertTrue(name(1).all { it.isLetterOrDigit() || it in "-_." }, name(1))
        assertTrue(name(1) != name(2))
        assertTrue(name(1) != Backdrops.fileName("tmdb:tv:1"))
    }

    @Test
    fun missingBackdropsOfContinueTitlesAreFetched() {
        val list = listOf(saved(1), saved(2), saved(3, backdrop = null))
        val plan = Backdrops.plan(list, files = setOf(name(1)), nowMs = now)
        assertEquals(listOf(saved(2)), plan.fetch)
        assertEquals(emptySet(), plan.delete)
        assertEquals(setOf(film(1).key), Backdrops.available(list, setOf(name(1)), now))
    }

    @Test
    fun whatLeftTheListOrIsOlderThanSixMonthsIsDeletedAndNotShown() {
        val list = listOf(saved(1, ageDays = 184), saved(2, ageDays = 182))
        val files = setOf(name(1), name(2), name(9), "half.tmp")
        val plan = Backdrops.plan(list, files, now)
        assertEquals(setOf(name(1), name(9), "half.tmp"), plan.delete)
        assertEquals(emptyList(), plan.fetch)
        assertEquals(setOf(film(2).key), Backdrops.available(list, files, now))
    }
}
