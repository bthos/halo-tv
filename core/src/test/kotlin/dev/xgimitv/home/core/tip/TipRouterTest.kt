package dev.xgimitv.home.core.tip

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.DAY
import dev.xgimitv.home.core.TestTime.HOUR
import dev.xgimitv.home.core.TestTime.SEC
import dev.xgimitv.home.core.TestTime.UTC
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.rank.LaunchEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The Tip router is the only "intelligence" on the device: a deterministic ladder with no model and no network (C4).
 * Ladder: valid pushed card, input woke, paused media, usage evidence, last app, first step. Every proposal prints its evidence or is not shown (UX-R4).
 */
class TipRouterTest {
    private val now = TestTime.EVENING // 21:40
    private val plex = "com.plexapp.android"
    private val kodi = "org.xbmc.kodi"
    private val env = TipEnv(installed = mapOf(plex to "Plex", kodi to "Kodi"), knownTileIds = setOf("movie"))

    /** [daysAgo] days before now, at [hour]:[minute] local (UTC) time. */
    private fun launch(pkg: String, daysAgo: Int, hour: Int = 21, minute: Int = 30) =
        LaunchEvent(pkg, TestTime.utc(2026, 12, 19, hour, minute) - daysAgo * DAY)

    private fun ctx(
        events: List<LaunchEvent> = emptyList(),
        now: Long = this.now,
        enabled: Boolean = true,
        wake: InputWake? = null,
        dismissals: List<Dismissal> = emptyList(),
        justClosed: String? = null,
        cards: List<IntentCard> = emptyList(),
        paused: List<PausedMedia> = emptyList(),
    ) = TipContext(now, UTC, enabled, events, wake, dismissals, justClosed, cards, paused)

    private fun assertFirstStep(c: TipContext) = assertEquals(TipKind.FIRST_STEP, TipRouter.route(c, env)?.kind)

    private fun card(
        id: String = "movie",
        action: CardAction = CardAction.HaTile("movie"),
        from: Long = now - HOUR,
        until: Long = now + HOUR,
        priority: Int = 0,
    ) = IntentCard(id, "Запустить «Кино»", action, "Вы включили проектор в 21:38", from, until, now = false, priority = priority)

    private fun evening(pkg: String, days: Int) = (1..days).map { launch(pkg, it) }

    // ---- usage evidence ----

    @Test
    fun resumeAppWhenOpenedOnEnoughRecentDaysAtThisHour() {
        val tip = TipRouter.route(ctx(evening(plex, 6)), env)!!
        assertEquals(TipKind.RESUME_APP, tip.kind)
        assertEquals("Предложение на сейчас", tip.kicker)
        assertEquals("Продолжить Plex", tip.title)
        assertEquals("6 из последних 7 вечеров в это время", tip.receipt)
        assertEquals("OK, открыть", tip.actionLabel)
        assertEquals(CardAction.Launch(LaunchAction.App(plex)), tip.action)
        assertEquals(false, tip.needsConfirm)
        assertEquals("app:$plex", tip.key)
    }

    @Test
    fun theReceiptSaysDaysOutsideTheEvening() {
        val morning = TestTime.utc(2026, 12, 19, 10, 0)
        val events = (1..3).map { launch(plex, it, hour = 10, minute = 10) }
        assertEquals("3 из последних 7 дней в это время", TipRouter.route(ctx(events, now = morning), env)!!.receipt)
    }

    @Test
    fun threeDaysIsTheThresholdAndTwoIsNot() {
        assertEquals(TipKind.RESUME_APP, TipRouter.route(ctx(evening(plex, 3)), env)!!.kind)
        // Two days is thin evidence: no counts are claimed, the router falls to the last-app rung.
        val thin = TipRouter.route(ctx(evening(plex, 2)), env)!!
        assertEquals(TipKind.LAST_APP, thin.kind)
    }

    @Test
    fun launchesFarFromThisHourDoNotCount() {
        val events = (1..5).map { launch(plex, it, hour = 9, minute = 0) }
        assertEquals(TipKind.LAST_APP, TipRouter.route(ctx(events), env)!!.kind)
    }

    @Test
    fun manyLaunchesOnOneDayCountAsOneDay() {
        val events = List(6) { launch(plex, 1, minute = 20 + it) }
        assertEquals(TipKind.LAST_APP, TipRouter.route(ctx(events), env)!!.kind)
    }

    @Test
    fun launchesOlderThanSevenDaysDoNotCount() {
        val events = listOf(launch(plex, 8), launch(plex, 9), launch(plex, 10))
        assertEquals(TipKind.LAST_APP, TipRouter.route(ctx(events), env)!!.kind)
    }

    @Test
    fun theAppWithTheMostDaysWinsAndTiesGoToTheLowerPackageName() {
        assertEquals("Продолжить Kodi", TipRouter.route(ctx(evening(plex, 4) + evening(kodi, 6)), env)!!.title)
        // "com.plexapp.android" sorts before "org.xbmc.kodi".
        assertEquals("Продолжить Plex", TipRouter.route(ctx(evening(kodi, 4) + evening(plex, 4)), env)!!.title)
    }

    // ---- last app ----

    @Test
    fun lastAppReportsWhenItWasOpenedAndNoCounts() {
        val tip = TipRouter.route(ctx(listOf(launch(plex, 1))), env)!!
        assertEquals(TipKind.LAST_APP, tip.kind)
        assertEquals("Последнее", tip.kicker)
        assertEquals("Plex", tip.title)
        assertEquals("открыто вчера в 21:30", tip.receipt)
        assertEquals(CardAction.Launch(LaunchAction.App(plex)), tip.action)
    }

    @Test
    fun lastAppIsTheMostRecentlyOpenedEligibleApp() {
        val events = listOf(launch(plex, 3), launch(kodi, 2))
        assertEquals("Kodi", TipRouter.route(ctx(events), env)!!.title)
    }

    @Test
    fun noHistoryGivesTheFirstStep() {
        assertFirstStep(ctx())
    }

    @Test
    fun theAppJustClosedIsNeverProposedAndTheNextRungIsUsed() {
        val onlyPlex = ctx(evening(plex, 6), justClosed = plex)
        assertFirstStep(onlyPlex)
        val withKodi = ctx(evening(plex, 6) + listOf(launch(kodi, 2)), justClosed = plex)
        assertEquals("Kodi", TipRouter.route(withKodi, env)!!.title)
    }

    @Test
    fun uninstalledAndExcludedAppsAreNeverProposed() {
        val events = evening(plex, 6) + evening("gone.app", 6) + evening(kodi, 6)
        val tip = TipRouter.route(ctx(events), env.copy(excluded = setOf(plex)))!!
        assertEquals("Продолжить Kodi", tip.title)
    }

    @Test
    fun suggestionsOffMeansNoTipWhateverTheEvidence() {
        val c = ctx(evening(plex, 6), enabled = false, wake = InputWake("hdmi2", now - 5 * SEC), cards = listOf(card()))
        assertNull(TipRouter.route(c, env))
    }

    // ---- input woke ----

    @Test
    fun anInputThatWokeWithinAMinuteBeatsUsageEvidence() {
        val tip = TipRouter.route(ctx(evening(plex, 6), wake = InputWake("hdmi2", now - 20 * SEC)), env)!!
        assertEquals(TipKind.INPUT_WOKE, tip.kind)
        assertEquals("Открыть HDMI 2", tip.title)
        assertEquals("HDMI 2 включился 20 секунд назад", tip.receipt)
        assertEquals(CardAction.Launch(LaunchAction.Input("hdmi2")), tip.action)
        assertEquals(false, tip.needsConfirm)
        assertEquals("input:hdmi2", tip.key)
    }

    @Test
    fun aWakeOlderThanAMinuteIsIgnored() {
        val tip = TipRouter.route(ctx(evening(plex, 6), wake = InputWake("hdmi2", now - 61 * SEC)), env)!!
        assertEquals(TipKind.RESUME_APP, tip.kind)
    }

    @Test
    fun aDismissedInputWakeStillShowsBecauseItIsFresh() {
        val c = ctx(wake = InputWake("hdmi1", now - 5 * SEC), dismissals = listOf(Dismissal("input:hdmi1", now - HOUR)))
        assertEquals(TipKind.INPUT_WOKE, TipRouter.route(c, env)!!.kind)
    }

    // ---- pushed cards ----

    @Test
    fun aValidPushedCardBeatsEverythingAndNeedsAConfirmWhenItChangesTheRoom() {
        val c = ctx(evening(plex, 6), wake = InputWake("hdmi2", now - 5 * SEC), cards = listOf(card()))
        val tip = TipRouter.route(c, env)!!
        assertEquals(TipKind.CARD, tip.kind)
        assertEquals("Предложение на сейчас", tip.kicker)
        assertEquals("Запустить «Кино»", tip.title)
        assertEquals("Вы включили проектор в 21:38", tip.receipt)
        assertEquals("OK, запустить", tip.actionLabel)
        assertEquals(CardAction.HaTile("movie"), tip.action)
        assertEquals(true, tip.needsConfirm)
        assertEquals("card:movie", tip.key)
    }

    @Test
    fun aCardThatLaunchesAnAppNeedsNoConfirm() {
        val c = ctx(cards = listOf(card(action = CardAction.Launch(LaunchAction.App(plex)))))
        val tip = TipRouter.route(c, env)!!
        assertEquals(false, tip.needsConfirm)
        assertEquals("OK, открыть", tip.actionLabel)
    }

    @Test
    fun aCardOutsideItsWindowIsIgnored() {
        val future = card(from = now + HOUR, until = now + 2 * HOUR)
        val expired = card(id = "old", from = now - 2 * HOUR, until = now - HOUR)
        assertFirstStep(ctx(cards = listOf(future, expired)))
    }

    @Test
    fun aHaCardForAnUnknownTileIsDroppedSoACardCannotInventARoomAction() {
        val c = ctx(cards = listOf(card(action = CardAction.HaTile("not-in-config"))))
        assertFirstStep(c)
    }

    @Test
    fun aLaunchCardForAnAppThatIsNotInstalledIsDropped() {
        val c = ctx(cards = listOf(card(action = CardAction.Launch(LaunchAction.App("gone.app")))))
        assertFirstStep(c)
    }

    @Test
    fun aCardForTheAppJustClosedIsDropped() {
        val c = ctx(justClosed = plex, cards = listOf(card(action = CardAction.Launch(LaunchAction.App(plex)))))
        assertFirstStep(c)
    }

    @Test
    fun theHighestPriorityCardWinsThenTheNewestThenTheLowerId() {
        val low = card(id = "low", priority = 1)
        val high = card(id = "high", priority = 5)
        assertEquals("card:high", TipRouter.route(ctx(cards = listOf(low, high)), env)!!.key)
        val older = card(id = "older", from = now - 3 * HOUR)
        val newer = card(id = "newer", from = now - HOUR)
        assertEquals("card:newer", TipRouter.route(ctx(cards = listOf(older, newer)), env)!!.key)
        val a = card(id = "a")
        val b = card(id = "b")
        assertEquals("card:a", TipRouter.route(ctx(cards = listOf(b, a)), env)!!.key)
    }

    // ---- "не сейчас" (BACK on the Tip) is evidence ----

    @Test
    fun aCardDismissedWithinADayIsSkippedAndTheNextRungIsUsed() {
        val c = ctx(evening(plex, 6), cards = listOf(card()), dismissals = listOf(Dismissal("card:movie", now - 2 * HOUR)))
        assertEquals(TipKind.RESUME_APP, TipRouter.route(c, env)!!.kind)
    }

    @Test
    fun anAppDismissedWithinADayIsNotProposedAgain() {
        val c = ctx(evening(plex, 6) + listOf(launch(kodi, 2)), dismissals = listOf(Dismissal("app:$plex", now - 3 * HOUR)))
        assertEquals("Kodi", TipRouter.route(c, env)!!.title)
    }

    @Test
    fun aDismissalOlderThanADayNoLongerCounts() {
        val c = ctx(evening(plex, 6), dismissals = listOf(Dismissal("app:$plex", now - 25 * HOUR)))
        assertEquals(TipKind.RESUME_APP, TipRouter.route(c, env)!!.kind)
    }

    // ---- paused media and the first step ----

    private val pausedPlex = listOf(PausedMedia(plex, "Дюна"))

    @Test
    fun theLadderIsCardThenInputThenPausedThenHabit() {
        val habit = evening(kodi, 6)
        val wake = InputWake("hdmi2", now - 20 * SEC)
        val all = ctx(habit, wake = wake, cards = listOf(card()), paused = pausedPlex)
        assertEquals(TipKind.CARD, TipRouter.route(all, env)!!.kind)
        assertEquals(TipKind.INPUT_WOKE, TipRouter.route(all.copy(cards = emptyList()), env)!!.kind)
        assertEquals(TipKind.PAUSED_MEDIA, TipRouter.route(ctx(habit, paused = pausedPlex), env)!!.kind)
        assertEquals(TipKind.RESUME_APP, TipRouter.route(ctx(habit), env)!!.kind)
    }

    @Test
    fun pausedMediaNamesTheTrackAndTheAppAndResumesIt() {
        val tip = TipRouter.route(ctx(paused = pausedPlex, justClosed = plex), env)!!
        assertEquals("Дюна", tip.title)
        assertEquals("на паузе в Plex", tip.receipt)
        assertEquals(TipAction.Resume(plex), tip.action)
    }

    @Test
    fun pausedMediaWithoutATitleIsNamedAfterItsApp() {
        assertEquals("Plex", TipRouter.route(ctx(paused = listOf(PausedMedia(plex, " "))), env)!!.title)
    }

    @Test
    fun pausedMediaOfHiddenUnknownOrDismissedAppsIsSkipped() {
        val paused = listOf(PausedMedia("gone.app", "x"), PausedMedia(plex, "y"), PausedMedia(kodi, "z"))
        assertEquals("z", TipRouter.route(ctx(paused = paused), env.copy(excluded = setOf(plex)))!!.title)
        assertEquals("z", TipRouter.route(ctx(paused = paused, dismissals = listOf(Dismissal("media:$plex", now))), env)!!.title)
    }

    @Test
    fun theFirstStepSpeaksOfTheDockOnlyWhenTheDockHasRoom() {
        val growing = TipRouter.route(ctx(), env.copy(dockHasRoom = true))!!
        assertEquals("Выберите приложение", growing.title)
        assertEquals("открытое займёт место в доке", growing.receipt)
        assertEquals(TipAction.ChooseApp, growing.action)
        assertEquals("", TipRouter.route(ctx(), env)!!.receipt)
    }

    @Test
    fun notNowLeavesNoFirstStep() {
        assertNull(TipRouter.route(ctx(dismissals = listOf(Dismissal("first-step", now - HOUR))), env))
    }
}
