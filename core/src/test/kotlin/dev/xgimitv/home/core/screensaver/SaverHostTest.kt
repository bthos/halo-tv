package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.system.AccessFacts
import dev.xgimitv.home.core.system.AccessId
import dev.xgimitv.home.core.system.AccessRows
import dev.xgimitv.home.core.system.LauncherIds
import dev.xgimitv.home.core.system.ServiceState
import dev.xgimitv.home.core.system.SystemScreen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** AC-2, AC-3, AC-4, AC-20: what the system has selected, what the settings page says, and when the Home timer runs. */
class SaverHostTest {
    private val pkg = LauncherIds.PACKAGE
    private val cls = LauncherIds.DREAM_SERVICE

    private fun selection(enabled: String?, components: String?) = DreamSettings.selection(enabled, components, pkg, cls)

    private fun facts(
        selection: DreamSelection = DreamSelection.OFF,
        homeOnly: Boolean = false,
        wasSelected: Boolean = false,
        timeout: Long = 300_000,
    ) = SaverFacts(selection, homeOnly, wasSelected, timeout)

    @Test
    fun theSelectionIsReadFromBothSettings() {
        assertEquals(DreamSelection.OURS, selection("1", "$pkg/$cls"))
        assertEquals(DreamSelection.OURS, selection("1", "$pkg/.saver.HaloDreamService"))
        // Unset means enabled on this device (the platform default).
        assertEquals(DreamSelection.OURS, selection(null, "$pkg/$cls"))
        assertEquals(DreamSelection.OFF, selection("0", "$pkg/$cls"))
        assertEquals(DreamSelection.OTHER, selection("1", "com.google.android.backdrop/.Backdrop"))
        assertEquals(DreamSelection.OTHER, selection("1", null))
    }

    @Test
    fun theStatusSaysWhereTheScreensaverWorks() {
        assertEquals(SaverStatus.OFF, SaverHost.status(facts()))
        assertEquals(SaverStatus.HOME_ONLY, SaverHost.status(facts(homeOnly = true)))
        assertEquals(SaverStatus.EVERYWHERE, SaverHost.status(facts(DreamSelection.OURS)))
        assertEquals(SaverStatus.LOST, SaverHost.status(facts(DreamSelection.OTHER, wasSelected = true)))
        assertEquals(SaverStatus.OFF, SaverHost.status(facts(DreamSelection.OTHER)))
        // Another screensaver was chosen, but Home still starts ours.
        assertEquals(SaverStatus.HOME_ONLY, SaverHost.status(facts(DreamSelection.OTHER, homeOnly = true, wasSelected = true)))
    }

    @Test
    fun theHomeTimerRunsOnlyOverHomeAndOnlyWithoutTheSystemDream() {
        val on = facts(homeOnly = true)
        assertEquals(270_000L, SaverHost.homeTimerMs(on, homeInFront = true))
        assertNull(SaverHost.homeTimerMs(on, homeInFront = false))
        assertNull(SaverHost.homeTimerMs(facts(), homeInFront = true))
        assertNull(SaverHost.homeTimerMs(facts(DreamSelection.OURS, homeOnly = true), homeInFront = true))
        assertEquals(270_000L, SaverHost.homeTimerMs(facts(DreamSelection.OTHER, homeOnly = true, wasSelected = true), homeInFront = true))
    }

    @Test
    fun aVeryShortSystemTimeoutStillGivesHalfAMinute() {
        assertEquals(30_000L, SaverHost.idleDelayMs(15_000))
        assertEquals(30_000L, SaverHost.idleDelayMs(60_000))
    }

    @Test
    fun theSettingsListSaysTheStateAndTheScene() {
        assertEquals("Выключена", SaverHost.summary(facts(), "Авто"))
        assertEquals("Только на Home · Авто", SaverHost.summary(facts(homeOnly = true), "Авто"))
        assertEquals("Включена · Камин", SaverHost.summary(facts(DreamSelection.OURS), "Камин"))
        assertEquals("Выбрана другая заставка", SaverHost.summary(facts(DreamSelection.OTHER, wasSelected = true), "Авто"))
    }

    @Test
    fun theStateLineSaysWhatHappensAndWhen() {
        assertEquals("Выключена.", SaverHost.stateLine(facts()))
        assertEquals(
            "Заставка появляется через 4 мин 30 с на главном экране; поверх приложений её нет.",
            SaverHost.stateLine(facts(homeOnly = true)),
        )
        assertEquals(
            "Включена везде. Запускается, когда проектор простаивает 5 мин (задаётся системой).",
            SaverHost.stateLine(facts(DreamSelection.OURS)),
        )
        assertEquals(
            "Система не запускает заставку Halo TV: выбрана другая или компонент не найден.",
            SaverHost.stateLine(facts(DreamSelection.OTHER, wasSelected = true)),
        )
    }

    private fun access(screensaver: Boolean?) = AccessRows.of(
        AccessFacts(
            homeIsOurs = true,
            homeKeyService = ServiceState.OFF,
            systemHomeOutranks = false,
            homeRoleAvailable = true,
            homeRoleHeld = true,
            mediaGranted = true,
            screensaver = screensaver,
        ),
    )

    @Test
    fun withoutASystemScreenThereIsNoScreensaverRow() {
        assertEquals(listOf(AccessId.HOME, AccessId.MEDIA), access(null).map { it.id })
    }

    @Test
    fun theScreensaverRowShowsTheTrueStateAndOpensTheSystemScreen() {
        val row = access(false).last()
        assertEquals(AccessId.SCREENSAVER, row.id)
        assertEquals(false, row.on)
        assertEquals(listOf(SystemScreen.SCREENSAVER, SystemScreen.SETTINGS), row.screens)
        assertEquals(true, access(true).last().on)
        assertEquals(AccessId.SCREENSAVER, AccessRows.focusAfter(access(false), AccessId.MEDIA))
    }
}
