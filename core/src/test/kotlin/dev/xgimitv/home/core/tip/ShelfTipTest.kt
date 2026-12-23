package dev.xgimitv.home.core.tip

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.DAY
import dev.xgimitv.home.core.TestTime.HOUR
import dev.xgimitv.home.core.TestTime.UTC
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.rtve.Programme
import dev.xgimitv.home.core.rtve.RtveLinks
import dev.xgimitv.home.core.shelf.ChannelLaunch
import dev.xgimitv.home.core.shelf.SavedTitle
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.TitleKind
import dev.xgimitv.home.core.shelf.TitleSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** media-shelf AC-30..AC-33: what the shelf may put in the centre, only on the user's own actions. */
class ShelfTipTest {
    private val now = TestTime.EVENING // Saturday 2026-12-19 21:40 UTC
    private val rtve = "rtve.tablet.android"
    private val plex = "com.plexapp.android"
    private val env = TipEnv(installed = mapOf(rtve to "RTVE Play", plex to "Plex"), knownTileIds = setOf("movie"))
    private val la1 = "1688877"

    private fun channel(id: String, name: String, days: Int) =
        (1..days).map { ChannelLaunch(id, name, TestTime.utc(2026, 12, 19, 21, 30) - it * DAY) }

    private val onAir = mapOf(la1 to Programme("Telediario 2", TestTime.utc(2026, 12, 19, 21, 0), TestTime.utc(2026, 12, 19, 22, 0)))
    private val watched = ShelfFacts(channelLaunches = channel(la1, "La 1", 4), nowPlaying = onAir)
    private val isabel = LeavingTitle("49552", "Isabel", TestTime.utc(2026, 12, 3, 10, 0))

    private fun evening(pkg: String) = (1..4).map { LaunchEvent(pkg, TestTime.utc(2026, 12, 19, 21, 30) - it * DAY) }

    private val yesterdayMorning = TestTime.utc(2026, 12, 18, 10, 0)

    private fun ctx(
        shelf: ShelfFacts,
        events: List<LaunchEvent> = emptyList(),
        dismissals: List<Dismissal> = emptyList(),
        cards: List<IntentCard> = emptyList(),
        paused: List<PausedMedia> = emptyList(),
        enabled: Boolean = true,
    ) = TipContext(now, UTC, enabled, events, dismissals = dismissals, cards = cards, paused = paused, shelf = shelf)

    private fun route(c: TipContext, e: TipEnv = env) = TipRouter.route(c, e)

    // ---- P-1 ----

    @Test
    fun channelAtThisTime() {
        val tip = assertNotNull(route(ctx(watched)))
        assertEquals(TipKind.CHANNEL_NOW, tip.kind)
        assertEquals("Сейчас в эфире", tip.kicker)
        assertEquals("La 1 · Telediario 2", tip.title)
        assertEquals("4 из последних 7 вечеров · идёт до 22:00", tip.receipt)
        assertEquals("OK, открыть", tip.actionLabel)
        assertEquals(TipAction.Open(RtveLinks.channel(la1)!!), tip.action)
        assertEquals("channel:$la1", tip.key)
        assertEquals(false, tip.needsConfirm)

        assertEquals(TipKind.FIRST_STEP, route(ctx(ShelfFacts(channelLaunches = channel(la1, "La 1", 2))))?.kind)
    }

    @Test
    fun withOldDataOnlyTheChannelName() {
        val ended = mapOf(la1 to Programme("Telediario 2", now - 2 * HOUR, now - HOUR))
        for (playing in listOf(ended, emptyMap())) {
            val tip = assertNotNull(route(ctx(watched.copy(nowPlaying = playing))))
            assertEquals("La 1", tip.title)
            assertEquals("4 из последних 7 вечеров", tip.receipt)
        }
    }

    // ---- ladder ----

    @Test
    fun ladderOrder() {
        val both = watched.copy(leaving = listOf(isabel))
        val card = IntentCard("c", "Запустить «Кино»", CardAction.HaTile("movie"), "Вы дома", now - HOUR, now + HOUR, now = false, priority = 0)
        assertEquals(TipKind.CARD, route(ctx(both, cards = listOf(card)))?.kind)
        assertEquals(TipKind.PAUSED_MEDIA, route(ctx(both, paused = listOf(PausedMedia(plex, "Фильм"))))?.kind)
        assertEquals(TipKind.CHANNEL_NOW, route(ctx(both, events = evening(plex)))?.kind)

        val noChannel = both.copy(channelLaunches = emptyList())
        assertEquals(TipKind.RESUME_APP, route(ctx(noChannel, events = evening(plex)))?.kind)
        assertEquals(TipKind.LEAVING, route(ctx(noChannel, events = listOf(LaunchEvent(plex, yesterdayMorning))))?.kind)

        val withoutRtve = env.copy(installed = mapOf(plex to "Plex"))
        assertEquals(TipKind.FIRST_STEP, route(ctx(both), withoutRtve)?.kind)
        assertEquals(TipKind.FIRST_STEP, route(ctx(both), env.copy(excluded = setOf(rtve)))?.kind)
    }

    @Test
    fun dismissedJustClosedOrDisabledIsNotProposed() {
        val two = watched.copy(channelLaunches = channel(la1, "La 1", 4) + channel("1688885", "La 2", 3))
        val back = listOf(Dismissal("channel:$la1", now - HOUR))
        assertEquals("La 2", route(ctx(two, dismissals = back))?.title)
        assertEquals("La 2", route(ctx(two.copy(justClosedKey = "channel:$la1")))?.title)
        assertNotEquals(TipKind.CHANNEL_NOW, route(ctx(watched, dismissals = back))?.kind)
        assertNull(route(ctx(watched.copy(leaving = listOf(isabel)), enabled = false)))
    }

    // ---- P-2 ----

    private val key = "title:rtve:pr:49552"

    @Test
    fun leavingRtve() {
        val tip = assertNotNull(route(ctx(ShelfFacts(leaving = listOf(isabel)))))
        assertEquals(TipKind.LEAVING, tip.kind)
        assertEquals("Из вашего списка", tip.kicker)
        assertEquals("Isabel", tip.title)
        assertEquals("в списке с 3 декабря · RTVE: последняя возможность", tip.receipt)
        assertEquals(TipAction.Open(RtveLinks.programme("49552")!!), tip.action)
        assertEquals(key, tip.key)
    }

    @Test
    fun aSecondBackEndsIt() {
        val once = Leaving.afterBack(emptyMap(), key)
        assertEquals(TipKind.LEAVING, route(ctx(ShelfFacts(leaving = listOf(isabel), backCounts = once)))?.kind)
        val twice = Leaving.afterBack(once, key)
        assertEquals(TipKind.FIRST_STEP, route(ctx(ShelfFacts(leaving = listOf(isabel), backCounts = twice)))?.kind)
        assertEquals(emptyMap(), Leaving.afterBack(emptyMap(), "channel:$la1"), "only a leaving title is ended for good")
    }

    @Test
    fun onlyRtveTitlesCanBeLeaving() {
        fun t(source: TitleSource, id: String) = ShelfTitle(source, id, TitleKind.FILM, "n$id")
        val watchlist = listOf(
            SavedTitle(t(TitleSource.RTVE, "2"), atMs = 300),
            SavedTitle(t(TitleSource.RTVE, "1"), atMs = 100),
            SavedTitle(t(TitleSource.RTVE, "7"), atMs = 200),
            SavedTitle(t(TitleSource.TMDB, "3"), atMs = 50),
        )
        val expiring = listOf(t(TitleSource.RTVE, "1"), t(TitleSource.RTVE, "2"), t(TitleSource.RTVE, "3"))
        assertEquals(
            listOf(LeavingTitle("1", "n1", 100), LeavingTitle("2", "n2", 300)),
            Leaving.of(watchlist, expiring),
        )
    }

    // ---- P-3 ----

    private val lastOpened = SavedTitle(
        ShelfTitle(TitleSource.RTVE, "49552", TitleKind.SERIES, "Isabel"),
        atMs = TestTime.utc(2026, 12, 18, 22, 10),
        openedWith = rtve,
    )

    @Test
    fun lastTitleInsteadOfTheApp() {
        val facts = ShelfFacts(lastTitle = lastOpened)
        for ((events, kind) in listOf(listOf(LaunchEvent(rtve, yesterdayMorning)) to TipKind.LAST_APP, evening(rtve) to TipKind.RESUME_APP)) {
            val tip = assertNotNull(route(ctx(facts, events = events)))
            assertEquals(kind, tip.kind)
            assertEquals("Последнее", tip.kicker)
            assertEquals("Isabel", tip.title)
            assertEquals("открывали вчера в 22:10 в RTVE Play", tip.receipt)
            assertEquals(TipAction.Open(RtveLinks.programme("49552")!!), tip.action)
            assertEquals("app:$rtve", tip.key)
        }

        // Another app's habit is not reworded, and a title just closed is not named again.
        assertEquals("Plex", route(ctx(facts, events = listOf(LaunchEvent(plex, yesterdayMorning))))?.title)
        val closed = route(ctx(facts.copy(justClosedKey = key), events = listOf(LaunchEvent(rtve, yesterdayMorning))))!!
        assertEquals("RTVE Play", closed.title)
        assertEquals(CardAction.Launch(LaunchAction.App(rtve)), closed.action)
    }
}
