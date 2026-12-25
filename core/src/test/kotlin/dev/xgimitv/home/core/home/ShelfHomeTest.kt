package dev.xgimitv.home.core.home

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.UTC
import dev.xgimitv.home.core.tip.TipContext
import kotlin.test.Test
import kotlin.test.assertEquals

/** media-shelf AC-3, AC-20, AC-22, AC-28 as seen on the Home shelf zone (ux-design §2). Built from local facts only. */
class ShelfHomeTest {
    private val now = TestTime.EVENING // 19 December, 21:40
    private val today = TestTime.utc(2026, 12, 19, 18, 0)
    private val yesterday = TestTime.utc(2026, 12, 18, 18, 0)

    private fun content(shelf: ShelfAvailability): List<ContentItem> =
        HomeBuilder.build(HomeInputs(cfg(), installed = emptyMap(), shelf = shelf, ctx = TipContext(now, UTC)))
            .content.map { it as ContentItem }

    private fun tile(shelf: ShelfAvailability, id: String) = content(shelf).single { it.id == id }

    @Test
    fun noKeyDisablesOnlyTrends() {
        val tiles = content(ShelfAvailability())
        assertEquals(
            listOf("content:continue", "content:watchlist", "content:trending", "content:rtve", "content:channels"),
            tiles.map { it.id },
        )
        assertEquals(listOf("Продолжить", "Мой список", "Нужен ключ TMDB", "RTVE", "Телеканалы"), tiles.map { it.label })
        assertEquals("OK — добавить с телефона", tiles[2].status)
        assertEquals(listOf(false, false, true, false, false), tiles.map { it.setup })
    }

    @Test
    fun aRejectedKeySaysReplace() {
        val tile = tile(ShelfAvailability(tokenSet = true, keyRejected = true), "content:trending")
        assertEquals("Ключ TMDB не принят", tile.label)
        assertEquals("OK — заменить", tile.status)
        assertEquals(true, tile.setup)
    }

    @Test
    fun channelsTileIsAlwaysThere() {
        fun channels(shelf: ShelfAvailability) = tile(shelf, "content:channels")
        assertEquals("добавить каналы", channels(ShelfAvailability(channelCount = null)).status)
        assertEquals("84 канала", channels(ShelfAvailability(channelCount = 84)).status)
        val stale = channels(ShelfAvailability(channelCount = 84, channelsStaleSinceMs = today))
        assertEquals("список от 18:00", stale.status)
        assertEquals(true, stale.stale)
    }

    @Test
    fun rtveDisabledByConfig() {
        assertEquals(
            listOf("content:continue", "content:watchlist", "content:trending", "content:channels"),
            content(ShelfAvailability(rtve = null)).map { it.id },
        )
    }

    @Test
    fun statusLinesFollowTheFeed() {
        // feed -> (trends text, RTVE text, stale mark)
        val cases = listOf(
            FeedState(refreshedAtMs = today) to Triple("обновлено в 18:00", "эфир и кино", false),
            FeedState() to Triple("ещё не обновлялось", "ещё не обновлялось", false),
            FeedState(online = false) to Triple("нет сети", "нет сети", true),
            FeedState(refreshedAtMs = today, online = false) to Triple("нет сети · от 18:00", "нет сети · от 18:00", true),
            FeedState(refreshedAtMs = today, failing = true) to Triple("не отвечает · от 18:00", "не отвечает · от 18:00", true),
            FeedState(refreshedAtMs = yesterday) to Triple("обновлено вчера", "обновлено вчера", true),
        )
        for ((feed, expected) in cases) {
            val shelf = ShelfAvailability(tokenSet = true, trending = feed, rtve = feed)
            val trends = tile(shelf, "content:trending")
            val rtve = tile(shelf, "content:rtve")
            assertEquals(expected, Triple(trends.status, rtve.status, trends.stale), "$feed")
            assertEquals(expected.third, rtve.stale, "$feed")
        }
    }

    private fun withWindow(shelf: ShelfAvailability, views: Int = 12) =
        HomeBuilder.build(HomeInputs(cfg(), installed = emptyMap(), shelf = shelf, ctx = TipContext(now, UTC), windowViews = views))

    @Test
    fun theWindowTileIsSixthAndNeedsNeitherSetupNorNetwork() {
        val offline = FeedState(online = false)
        val tiles = withWindow(ShelfAvailability(trending = offline, rtve = offline)).content.map { it as ContentItem }
        assertEquals(6, tiles.size)
        val window = tiles.last()
        assertEquals("content:window", window.id)
        assertEquals("Окно", window.label)
        assertEquals(ContentKind.WINDOW, window.kind)
        assertEquals("12 видов", window.status)
        assertEquals(false, window.setup)
        assertEquals(false, window.stale)
    }

    @Test
    fun theWindowTileStaysWithNoVisibleViews() {
        val window = withWindow(ShelfAvailability(), views = 0).content.last() as ContentItem
        assertEquals("content:window", window.id)
        assertEquals("0 видов", window.status)
    }

    @Test
    fun withRtveOffTheWindowTileIsFifth() {
        val ids = withWindow(ShelfAvailability(rtve = null)).content.map { it.id }
        assertEquals(
            listOf("content:continue", "content:watchlist", "content:trending", "content:channels", "content:window"),
            ids,
        )
    }

    @Test
    fun downOnHomeReachesTheWindowTileAndStopsThere() {
        val home = withWindow(ShelfAvailability())
        var focus = HomeFocus.move(home, HomeFocus.hub, Key.RIGHT)
        repeat(10) { focus = HomeFocus.move(home, focus, Key.DOWN) }
        assertEquals("content:window", home.idOf(focus))
    }
}
