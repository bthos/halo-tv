package dev.xgimitv.home.core.home

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.DAY
import dev.xgimitv.home.core.TestTime.UTC
import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.status.ChipId
import dev.xgimitv.home.core.status.StatusInputs
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.IntentCard
import dev.xgimitv.home.core.tip.TipContext
import dev.xgimitv.home.core.tip.TipKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Home content is computed once, between wake and first frame, from local data only (UX-R2, UX-R6, UX-R13). */
class HomeBuilderTest {
    private val now = TestTime.EVENING
    private val plex = "com.plexapp.android"
    private val kodi = "org.xbmc.kodi"
    private val installed = mapOf(plex to "Plex", kodi to "Kodi")

    private fun inputs(
        config: dev.xgimitv.home.core.config.Config = cfg(),
        installed: Map<String, String> = this.installed,
        roomInputs: List<String> = emptyList(),
        haTiles: List<HaTileSpec> = emptyList(),
        shelf: ShelfAvailability = ShelfAvailability(),
        ctx: TipContext = TipContext(now, UTC),
        status: StatusInputs = StatusInputs(),
        grownDock: List<String?> = emptyList(),
    ) = HomeInputs(config, installed, grownDock, roomInputs, haTiles, shelf, ctx, status)

    private fun ha(id: String, confirm: Boolean = false) = HaTileSpec(id, id.uppercase(), confirm, TileStatus(TileState.OFF, "выключено"))

    @Test
    fun aFreshInstallStillBuildsAWholeStableHome() {
        val m = HomeBuilder.build(inputs(installed = emptyMap()))
        assertEquals(TipKind.FIRST_STEP, m.tip?.kind)
        assertEquals("открытое займёт место в доке", m.tip?.receipt)
        assertEquals(listOf("info:room"), m.ids(Zone.ROOM))
        assertEquals(listOf("content:continue", "content:watchlist", "content:trending"), m.ids(Zone.CONTENT))
        assertEquals(listOf("dock:apps", "dock:settings"), m.ids(Zone.DOCK))
        assertEquals(emptyList(), m.ids(Zone.STRIP))
        assertEquals("Комната не настроена", (m.room.single() as InfoItem).label)
    }

    @Test
    fun theDockIsPinnedAppsInConfigOrderThenTheTwoEndcaps() {
        val conf = cfg("""{"schema":1,"dock":["$plex","gone.app","$kodi"],"renames":{"$kodi":"Медиа"}}""")
        val m = HomeBuilder.build(inputs(config = conf))
        assertEquals(listOf("app:$plex", "app:$kodi", "dock:apps", "dock:settings"), m.ids(Zone.DOCK))
        assertEquals("Медиа", m.dock[1].label)
        assertEquals("Приложения", m.dock[2].label)
        assertEquals("Настройки", m.dock[3].label)
    }

    @Test
    fun aGrownDockKeepsHolesForFreeUninstalledAndHiddenPlaces() {
        val conf = cfg("""{"schema":1,"hidden":["$kodi"]}""")
        val m = HomeBuilder.build(inputs(config = conf, grownDock = listOf(null, "gone.app", kodi, plex)))
        assertEquals(listOf("app:$plex", "dock:apps", "dock:settings"), m.ids(Zone.DOCK))
        assertEquals(setOf(0, 1, 2, 4, 5), m.freeDockPlaces)
    }

    @Test
    fun aConfigDockOverridesTheGrownOneAndHasNoFreePlaces() {
        val conf = cfg("""{"schema":1,"dock":["$plex"]}""")
        val m = HomeBuilder.build(inputs(config = conf, grownDock = listOf(kodi)))
        assertEquals(listOf("app:$plex", "dock:apps", "dock:settings"), m.ids(Zone.DOCK))
        assertEquals(emptySet(), m.freeDockPlaces)
    }

    @Test
    fun anEmptyGrownDockIsEnteredAtAllAppsAndBackReturnsToTheCentre() {
        val m = HomeBuilder.build(inputs(installed = emptyMap()))
        assertEquals((0..5).toSet(), m.freeDockPlaces)
        val dock = HomeFocus.move(m, HomeFocus.hub, Key.DOWN)
        assertEquals("dock:apps", m.idOf(dock))
        assertEquals(BackResult.MoveTo(HomeFocus.hub), HomeFocus.back(m, dock))
    }

    @Test
    fun focusStepsOverAHoleInTheDock() {
        val m = HomeBuilder.build(inputs(grownDock = listOf(plex, null, kodi)))
        val first = HomeFocus.move(m, HomeFocus.hub, Key.DOWN)
        assertEquals("app:$plex", m.idOf(first))
        assertEquals("app:$kodi", m.idOf(HomeFocus.move(m, first, Key.RIGHT)))
    }

    @Test
    fun theDockNeverReordersByUsage() {
        val conf = cfg("""{"schema":1,"dock":["$plex","$kodi"]}""")
        val kodiOften = (1..6).map { LaunchEvent(kodi, now - it * DAY) }
        val m = HomeBuilder.build(inputs(config = conf, ctx = TipContext(now, UTC, events = kodiOften)))
        assertEquals(listOf("app:$plex", "app:$kodi", "dock:apps", "dock:settings"), m.ids(Zone.DOCK))
    }

    @Test
    fun theRoomListsInputsThenHaTilesInConfigOrderAndIgnoresUnknownInputs() {
        val m = HomeBuilder.build(inputs(roomInputs = listOf("hdmi1", "hdmi9", "av"), haTiles = listOf(ha("light"), ha("movie", confirm = true))))
        assertEquals(listOf("input:hdmi1", "input:av", "ha:light", "ha:movie"), m.ids(Zone.ROOM))
        assertEquals(listOf("HDMI 1", "AV", "LIGHT", "MOVIE"), m.room.map { it.label })
        assertEquals(true, (m.room[3] as HaTileItem).confirm)
    }

    @Test
    fun atMostEightHaTilesAreShownInConfigOrder() {
        val tiles = (1..10).map { ha("t$it") }
        val m = HomeBuilder.build(inputs(haTiles = tiles))
        assertEquals((1..8).map { "ha:t$it" }, m.ids(Zone.ROOM))
    }

    @Test
    fun contentTilesCarryFactsNotAdjectives() {
        val shelf = ShelfAvailability(
            tokenSet = true,
            continueCount = 3,
            watchlistCount = 12,
            trendingRefreshedAtMs = TestTime.utc(2026, 12, 19, 18, 0),
            channelCount = 84,
        )
        val m = HomeBuilder.build(inputs(shelf = shelf))
        assertEquals(listOf("content:continue", "content:watchlist", "content:trending", "content:channels"), m.ids(Zone.CONTENT))
        assertEquals(listOf("Продолжить", "Мой список", "Тренды", "Телеканалы"), m.content.map { it.label })
        assertEquals(listOf("3 позиции", "12 позиций", "обновлено 18:00", "84 канала"), m.content.map { (it as ContentItem).status })
    }

    @Test
    fun emptyListsSayWhatIsMissing() {
        val m = HomeBuilder.build(inputs(shelf = ShelfAvailability(tokenSet = true)))
        assertEquals("ничего не открывали", (m.content[0] as ContentItem).status)
        assertEquals("список пуст", (m.content[1] as ContentItem).status)
    }

    @Test
    fun withoutATokenTrendingBecomesTheSetupTileInPlace() {
        val without = HomeBuilder.build(inputs(shelf = ShelfAvailability(tokenSet = false)))
        val with = HomeBuilder.build(inputs(shelf = ShelfAvailability(tokenSet = true)))
        val setup = without.content[2] as ContentItem
        assertEquals(true, setup.setup)
        assertEquals("Нужен ключ TMDB", setup.label)
        assertEquals(false, (with.content[2] as ContentItem).setup)
        // UX-R13: the setup tile takes the place of the feature's tile and moves nothing else.
        assertEquals(with.ids(Zone.CONTENT), without.ids(Zone.CONTENT))
    }

    @Test
    fun withoutAPlaylistChannelsAreAbsentAndNothingShifts() {
        val m = HomeBuilder.build(inputs(shelf = ShelfAvailability(tokenSet = true, channelCount = null)))
        assertEquals(3, m.content.size)
        assertTrue(m.content.none { (it as ContentItem).kind == ContentKind.CHANNELS })
    }

    @Test
    fun theTipComesFromTheRouterAndSkipsHiddenAppsAndTheLauncherItself() {
        val events = (1..6).map { LaunchEvent(plex, now - it * DAY - 10 * 60_000) }
        val visible = HomeBuilder.build(inputs(ctx = TipContext(now, UTC, events = events)))
        assertEquals(TipKind.RESUME_APP, assertNotNull(visible.tip).kind)

        val hidden = HomeBuilder.build(inputs(config = cfg("""{"schema":1,"hidden":["$plex"]}"""), ctx = TipContext(now, UTC, events = events)))
        assertEquals(TipKind.FIRST_STEP, hidden.tip?.kind)

        val self = (1..6).map { LaunchEvent(dev.xgimitv.home.core.system.LauncherIds.PACKAGE, now - it * DAY - 10 * 60_000) }
        val withSelf = HomeBuilder.build(inputs(installed = installed + (dev.xgimitv.home.core.system.LauncherIds.PACKAGE to "Halo TV"), ctx = TipContext(now, UTC, events = self)))
        assertEquals(TipKind.FIRST_STEP, withSelf.tip?.kind)
    }

    @Test
    fun aPushedHaCardIsOnlyAcceptedWhenConfigDefinesItsTile() {
        val card = IntentCard("c", "Запустить «Кино»", CardAction.HaTile("movie"), "Вы включили проектор в 21:38", now - 1000, now + 60_000, now = false, priority = 0)
        val ctx = TipContext(now, UTC, cards = listOf(card))
        assertEquals(TipKind.FIRST_STEP, HomeBuilder.build(inputs(ctx = ctx)).tip?.kind)
        assertEquals(TipKind.CARD, assertNotNull(HomeBuilder.build(inputs(ctx = ctx, haTiles = listOf(ha("movie", confirm = true)))).tip).kind)
    }

    @Test
    fun theStripIsBuiltFromTheStatusInputs() {
        val m = HomeBuilder.build(inputs(status = StatusInputs(micLive = true, logCount = 2)))
        assertEquals(listOf("chip:MIC", "chip:LOG"), m.ids(Zone.STRIP))
        assertEquals(ChipId.MIC, m.strip.first().id)
    }

    @Test
    fun theSameInputsAlwaysGiveTheSameHome() {
        val conf = cfg("""{"schema":1,"dock":["$plex","$kodi"]}""")
        val events = (1..6).map { LaunchEvent(plex, now - it * DAY - 10 * 60_000) }
        val i = inputs(config = conf, roomInputs = listOf("hdmi1"), haTiles = listOf(ha("light")), ctx = TipContext(now, UTC, events = events))
        assertEquals(HomeBuilder.build(i), HomeBuilder.build(i))
        assertIs<HomeModel>(HomeBuilder.build(i))
    }
}
