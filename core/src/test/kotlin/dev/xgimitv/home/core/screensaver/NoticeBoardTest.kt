package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.MIN
import dev.xgimitv.home.core.TestTime.SEC
import dev.xgimitv.home.core.TestTime.UTC
import dev.xgimitv.home.core.message.Message
import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.system.Playback
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.IntentCard
import dev.xgimitv.home.core.tip.TipContext
import dev.xgimitv.home.core.tip.TipEnv
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AC-13 / AC-14: which card the wall may show. */
class CardSelectorTest {
    private val now = TestTime.EVENING
    private val plex = "com.plexapp.android"
    private val env = TipEnv(installed = mapOf(plex to "Plex"), knownTileIds = setOf("movie"))
    private val lastApp = TipContext(now, UTC, events = listOf(LaunchEvent(plex, now - 24 * 60 * MIN)))
    private val pushed = IntentCard("c1", "Киновечер", CardAction.HaTile("movie"), "пятница, 21:00", 0, now + MIN, now = false, priority = 0)

    private fun card(
        tip: TipContext,
        part: DayPart = DayPart.EVENING,
        music: Boolean = false,
        settings: ScreensaverSettings = ScreensaverSettings(),
    ) = CardSelector.card(tip, env, part, music, settings)

    @Test
    fun aPushedCardComesBeforeResumeAndIsOnlyText() {
        val shown = card(lastApp.copy(cards = listOf(pushed)))!!
        assertEquals("Киновечер", shown.title)
        assertEquals("пятница, 21:00", shown.reason)
    }

    @Test
    fun resumeByEvidenceCarriesTheSameReasonAsHome() {
        val shown = card(lastApp)!!
        assertEquals("Plex", shown.title)
        assertEquals("открыто вчера в 21:40", shown.reason)
    }

    @Test
    fun theFirstStepIsNotACard() {
        assertNull(card(TipContext(now, UTC)))
    }

    @Test
    fun suggestionsOffShowsNoCard() {
        assertNull(card(lastApp.copy(suggestionsEnabled = false, cards = listOf(pushed))))
    }

    @Test
    fun atNightAndWithMusicCardsNeedTheirOwnSwitch() {
        assertNull(card(lastApp, part = DayPart.NIGHT))
        assertNull(card(lastApp, music = true))
        val atNight = ScreensaverSettings(cardsAtNight = true)
        assertEquals("Plex", card(lastApp, part = DayPart.NIGHT, settings = atNight)?.title)
        assertNull(card(lastApp, part = DayPart.NIGHT, music = true, settings = atNight))
        assertEquals("Plex", card(lastApp, music = true, settings = ScreensaverSettings(cardsWithMusic = true))?.title)
    }
}

/** AC-13 timing, AC-24b the display-off offer, and one notice on the wall at a time (UX SD-6). */
class NoticeBoardTest {
    private val start = TestTime.EVENING
    private val card = WallCard("Предложение на сейчас", "Продолжить Plex", "открыто вчера в 21:40")
    private val playing = MusicState().reduce(listOf(SessionTrack("com.spotify.tv.android", Playback.PLAYING, "Song")), start)
    private val message = Message("Home Assistant", "Стиральная машина закончила")

    private fun NoticeBoard.at(
        ms: Long,
        card: WallCard? = this@NoticeBoardTest.card,
        music: MusicState = MusicState(),
        settings: ScreensaverSettings = ScreensaverSettings(),
        path: OffPath = OffPath.POWER_MENU,
    ) = tick(start + ms, card, music, settings, path)

    private fun board() = NoticeBoard(start, UTC)

    /** Ticks every second up to [ms], as the host does. */
    private fun NoticeBoard.ticks(
        ms: Long,
        card: WallCard? = null,
        music: MusicState = playing,
        settings: ScreensaverSettings = ScreensaverSettings(),
        path: OffPath = OffPath.POWER_MENU,
        from: Long = 0,
    ) = (from..ms step SEC).fold(this) { b, t -> b.at(t, card, music, settings, path) }

    @Test
    fun theFirstCardWaitsTenSecondsStaysTwentyAndReturnsAfterFiveMinutes() {
        var b = board().at(0)
        assertNull(b.notice)
        b = b.at(9 * SEC)
        assertNull(b.notice)
        b = b.at(10 * SEC)
        assertEquals(Notice.Card(card), b.notice)
        b = b.at(29 * SEC)
        assertEquals(Notice.Card(card), b.notice)
        b = b.at(30 * SEC)
        assertNull(b.notice)
        b = b.at(5 * MIN)
        assertNull(b.notice)
        assertEquals(Notice.Card(card), b.at(5 * MIN + 10 * SEC).notice)
    }

    @Test
    fun aCardThatIsNoLongerAllowedLeavesAtOnce() {
        val b = board().at(10 * SEC)
        assertNull(b.at(11 * SEC, card = null).notice)
    }

    @Test
    fun previewRunsTheCardThreeTimesFaster() {
        var b = NoticeBoard(start, UTC, timing = NoticeTiming.PREVIEW).at(3 * SEC)
        assertEquals(Notice.Card(card), b.notice)
        b = b.at(9 * SEC)
        assertNull(b.notice)
    }

    @Test
    fun aMessageTakesTheSlotForSevenSecondsAndIsLoggedOnce() {
        var b = board().at(10 * SEC).message(message, start + 11 * SEC, ScreensaverSettings())
        b = b.at(11 * SEC)
        assertEquals(message.text, (b.notice as Notice.Msg).card.line)
        assertEquals(listOf(message.text), b.log.entries.map { it.text })
        b = b.at(18 * SEC)
        assertTrue(b.notice !is Notice.Msg)
        assertEquals(1, b.log.count)
    }

    @Test
    fun withMessagesOffTheMessageGoesToTheLogOnly() {
        val off = ScreensaverSettings(messages = false)
        val b = board().message(message, start + SEC, off).at(SEC, card = null, settings = off)
        assertNull(b.notice)
        assertEquals(1, b.log.count)
    }

    @Test
    fun theOfferAppearsAfterTheDelayOnlyOnce() {
        var b = board().ticks(59 * SEC)
        assertNull(b.notice)
        b = b.ticks(60 * SEC, from = 60 * SEC)
        assertEquals(Notice.Prompt(PromptVariant.POWER_MENU), b.notice)
        b = b.ticks(74 * SEC, from = 61 * SEC)
        assertEquals(Notice.Prompt(PromptVariant.POWER_MENU), b.notice)
        b = b.ticks(10 * MIN, from = 75 * SEC)
        assertNull(b.notice)
        assertEquals(false, b.screenOff)
    }

    @Test
    fun musicThatWasAlreadyPlayingCountsFromTheStartOfTheDream() {
        val earlier = MusicState().reduce(listOf(SessionTrack("p", Playback.PLAYING, "Song")), start - 30 * MIN)
        val s = ScreensaverSettings(promptDelaySec = 30)
        val b = board().ticks(29 * SEC, music = earlier, settings = s)
        assertNull(b.notice)
        assertEquals(Notice.Prompt(PromptVariant.POWER_MENU), b.at(30 * SEC, null, earlier, s).notice)
    }

    @Test
    fun aDismissedOfferDoesNotComeBack() {
        val b = board().ticks(60 * SEC).dismissPrompt()
        assertNull(b.notice)
        assertNull(b.ticks(5 * MIN, from = 61 * SEC).notice)
    }

    @Test
    fun thereIsNoOfferWhenItIsSwitchedOffOrTheDeviceHasNoPath() {
        assertNull(board().ticks(2 * MIN, settings = ScreensaverSettings(screenOff = ScreenOffMode.NEVER)).notice)
        assertNull(board().ticks(60 * SEC, path = OffPath.NONE).notice)
        assertNull(board().ticks(2 * MIN, music = MusicState()).notice)
    }

    @Test
    fun aPauseTakesTheOfferAway() {
        val paused = playing.reduce(emptyList(), start + 61 * SEC)
        val b = board().ticks(60 * SEC).at(61 * SEC, null, paused)
        assertNull(b.notice)
    }

    @Test
    fun switchingOffByItselfHappensAtTheDelayWithTheNoticeInTheLastFifteenSeconds() {
        val auto = ScreensaverSettings(screenOff = ScreenOffMode.AUTO)
        var b = board().ticks(44 * SEC, settings = auto, path = OffPath.DIRECT)
        assertNull(b.notice)
        b = b.ticks(45 * SEC, settings = auto, path = OffPath.DIRECT, from = 45 * SEC)
        assertEquals(Notice.Prompt(PromptVariant.AUTO), b.notice)
        b = b.ticks(59 * SEC, settings = auto, path = OffPath.DIRECT, from = 46 * SEC)
        assertEquals(false, b.screenOff)
        b = b.ticks(60 * SEC, settings = auto, path = OffPath.DIRECT, from = 60 * SEC)
        assertEquals(true, b.screenOff)
    }

    @Test
    fun switchingOffByItselfNeedsTheOneStepPath() {
        val auto = ScreensaverSettings(screenOff = ScreenOffMode.AUTO)
        val b = board().ticks(60 * SEC, settings = auto, path = OffPath.POWER_MENU)
        assertEquals(Notice.Prompt(PromptVariant.POWER_MENU), b.notice)
        assertEquals(false, b.ticks(3 * MIN, settings = auto, path = OffPath.POWER_MENU, from = 61 * SEC).screenOff)
    }

    @Test
    fun theOfferBeatsAMessageWhichBeatsACardAndTheOthersWait() {
        val s = ScreensaverSettings(cardsWithMusic = true, promptDelaySec = 30)
        var b = board().ticks(30 * SEC, card = card, settings = s)
        assertEquals(Notice.Prompt(PromptVariant.POWER_MENU), b.notice)
        b = b.message(message, start + 31 * SEC, s).at(31 * SEC, card, playing, s)
        assertEquals(Notice.Prompt(PromptVariant.POWER_MENU), b.notice)
        assertEquals(1, b.log.count)
        b = b.dismissPrompt().at(32 * SEC, card, playing, s)
        assertTrue(b.notice is Notice.Msg)
        assertEquals(1, b.log.count)
    }

    @Test
    fun aCardDueWhileTheSlotIsTakenKeepsItsFullTime() {
        var b = board().message(message, start + 9 * SEC, ScreensaverSettings()).at(9 * SEC)
        b = b.at(10 * SEC)
        assertTrue(b.notice is Notice.Msg)
        b = b.at(16 * SEC)
        assertEquals(Notice.Card(card), b.notice)
        assertEquals(Notice.Card(card), b.at(35 * SEC).notice)
    }
}
