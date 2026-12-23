package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.DAY
import dev.xgimitv.home.core.TestTime.UTC
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.TitleKind
import dev.xgimitv.home.core.shelf.TitleSource
import dev.xgimitv.home.core.system.Playback
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** AC-6: one deterministic choice of scene. AC-8 fallback, AC-17 broken scene, AC-19 clock, UX reason line. */
class SceneRouterTest {
    private val morning = TestTime.utc(2026, 12, 19, 8, 0)
    private val day = TestTime.utc(2026, 12, 19, 14, 0)
    private val evening = TestTime.utc(2026, 12, 19, 20, 0)
    private val night = TestTime.utc(2026, 12, 19, 23, 30)

    private val dune = ShelfTitle(TitleSource.TMDB, "438631", TitleKind.FILM, "Дюна")
    private val titlePick = ContextPick("com.plexapp.android", "Plex", dune, evening - 3600_000)
    private val appPick = ContextPick("com.plexapp.android", "Plex", null, TestTime.utc(2026, 12, 19, 21, 40) - DAY)

    private val music = MusicState().reduce(listOf(SessionTrack("com.spotify.tv.android", Playback.PLAYING, "Song")), evening)

    private fun route(
        now: Long = evening,
        settings: ScreensaverSettings = ScreensaverSettings(),
        context: ContextPick? = null,
        music: MusicState = MusicState(),
        broken: Set<SceneId> = emptySet(),
        ready: Set<SceneId> = setOf(SceneId.FIRE, SceneId.SOFT_LIGHT),
    ) = SceneRouter.route(SceneContext(now, UTC, settings, context, music, broken, ready))

    private fun pinned(scene: SceneId) = ScreensaverSettings(pinned = scene)

    @Test
    fun autoFollowsTheDayPartWithoutContext() {
        assertEquals(SceneId.SOFT_LIGHT, route(morning).scene)
        assertEquals(SceneId.SOFT_LIGHT, route(day).scene)
        assertEquals(SceneId.FIRE, route(evening).scene)
        assertEquals(SceneId.STARS, route(night).scene)
    }

    @Test
    fun autoOrderIsMusicThenNightThenContextThenMood() {
        assertEquals(SceneId.MUSIC, route(night, context = titlePick, music = music).scene)
        assertEquals(SceneId.STARS, route(night, context = titlePick).scene)
        assertEquals(SceneId.CONTEXT, route(evening, context = titlePick).scene)
        assertEquals(SceneId.FIRE, route(evening, context = appPick).scene)
    }

    @Test
    fun aPinnedSceneBeatsAutoButNotMusicAndKeepsTheCapOfTheHour() {
        val s = pinned(SceneId.FIRE)
        assertEquals(SceneId.FIRE, route(night, s, context = titlePick).scene)
        assertEquals(SceneId.FIRE, route(morning, s).scene)
        assertEquals(0.25f, route(night, s).cap, 0.001f)
        assertEquals(SceneId.MUSIC, route(evening, s, music = music).scene)
        assertEquals(SceneId.STARS, route(day, pinned(SceneId.STARS)).scene)
    }

    @Test
    fun aPinnedContextWithoutABackdropPlaysTheMoodScene() {
        assertEquals(SceneId.FIRE, route(evening, pinned(SceneId.CONTEXT)).scene)
        assertEquals(SceneId.FIRE, route(evening, pinned(SceneId.CONTEXT), context = appPick).scene)
        assertEquals(SceneId.CONTEXT, route(night, pinned(SceneId.CONTEXT), context = titlePick).scene)
    }

    @Test
    fun aBrokenSceneBecomesThePlainClock() {
        val plan = route(night, broken = setOf(SceneId.STARS))
        assertEquals(SceneId.PLAIN_CLOCK, plan.scene)
        assertEquals(ClockSpot.CENTER, plan.clock)
        assertNull(plan.reason)
        assertEquals(0.25f, plan.cap, 0.001f)
    }

    @Test
    fun theFallbackClockShowsEvenWithTheClockOff() {
        val plan = route(day, ScreensaverSettings(clock = ClockMode.NEVER), broken = setOf(SceneId.SOFT_LIGHT))
        assertEquals(SceneId.PLAIN_CLOCK, plan.scene)
        assertEquals(ClockSpot.CENTER, plan.clock)
    }

    @Test
    fun aClipThatIsNotReadyKeepsItsSceneAndReasonOnTheDrawnFallback() {
        val waiting = route(evening, ready = emptySet())
        assertEquals(SceneId.FIRE, waiting.scene)
        assertEquals(true, waiting.fallback)
        assertEquals(route(evening).reason, waiting.reason)
        assertEquals(false, route(evening).fallback)
        assertEquals(false, route(night, ready = emptySet()).fallback)
    }

    @Test
    fun theReasonLineSaysWhyAutoChose() {
        assertEquals("Авто · утро, 06:00-11:00", route(morning).reason)
        assertEquals("Авто · день, 11:00-18:00", route(day).reason)
        assertEquals("Авто · вечер, 18:00-23:00", route(evening).reason)
        assertEquals("Авто · ночь, 23:00-06:00", route(night).reason)
        assertEquals("Авто · играет музыка", route(evening, music = music).reason)
        assertEquals("Авто · вы смотрели «Дюна» сегодня в 19:00", route(evening, context = titlePick).reason)
        assertEquals("Авто · открывали Plex вчера в 21:40", route(evening, context = appPick).reason)
    }

    @Test
    fun theReasonLineFollowsTheNightWindowSetting() {
        val s = ScreensaverSettings(schedule = DaySchedule(nightStartMin = 30, nightEndMin = 7 * 60 + 30))
        assertEquals("Авто · вечер, 18:00-00:30", route(night, s).reason)
    }

    @Test
    fun aPinnedSceneGivesNoReasonUnlessMusicTakesOver() {
        assertNull(route(evening, pinned(SceneId.STARS)).reason)
        assertEquals("Авто · играет музыка", route(evening, pinned(SceneId.STARS), music = music).reason)
    }

    @Test
    fun theClockFollowsItsSetting() {
        assertNull(route(day).clock)
        assertNull(route(evening).clock)
        assertEquals(ClockSpot.CENTER, route(night).clock)
        assertEquals(ClockSpot.TOP_RIGHT, route(night, pinned(SceneId.FIRE)).clock)
        assertEquals(ClockSpot.TOP_RIGHT, route(day, ScreensaverSettings(clock = ClockMode.ALWAYS)).clock)
        assertNull(route(night, ScreensaverSettings(clock = ClockMode.NEVER)).clock)
    }

    @Test
    fun theSameInputsGiveTheSamePlan() {
        assertEquals(route(evening, context = titlePick), route(evening, context = titlePick))
    }
}
