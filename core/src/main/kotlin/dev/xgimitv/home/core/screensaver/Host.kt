package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.system.AccessibilitySettings

/** What the system would start on idle. */
enum class DreamSelection { OURS, OTHER, OFF }

object DreamSettings {
    /** [enabled] is `screensaver_enabled` (unset means on), [components] is `screensaver_components`. */
    fun selection(enabled: String?, components: String?, packageName: String, className: String): DreamSelection = when {
        enabled == "0" -> DreamSelection.OFF
        AccessibilitySettings.isEnabled(components?.replace(',', ':'), packageName, className) -> DreamSelection.OURS
        else -> DreamSelection.OTHER
    }
}

/** [wasSelected]: the system had us selected the last time it was looked at. [timeoutMs] is `screen_off_timeout`. */
data class SaverFacts(
    val selection: DreamSelection,
    val homeOnly: Boolean,
    val wasSelected: Boolean,
    val timeoutMs: Long,
)

enum class SaverStatus { OFF, HOME_ONLY, EVERYWHERE, LOST }

/** Where the screensaver works, and what the settings say about it. */
object SaverHost {
    private const val AHEAD_MS = 30_000L

    fun status(facts: SaverFacts): SaverStatus = when {
        facts.selection == DreamSelection.OURS -> SaverStatus.EVERYWHERE
        // Home's own timer runs whatever else the system has selected, so it wins over the lost selection.
        facts.homeOnly -> SaverStatus.HOME_ONLY
        facts.selection == DreamSelection.OTHER && facts.wasSelected -> SaverStatus.LOST
        else -> SaverStatus.OFF
    }

    /** Ahead of the system's own timeout, and never less than half a minute. */
    fun idleDelayMs(timeoutMs: Long): Long = maxOf(timeoutMs - AHEAD_MS, AHEAD_MS)

    /** How long Home waits before it starts the screensaver itself; null when it does not. */
    fun homeTimerMs(facts: SaverFacts, homeInFront: Boolean): Long? =
        if (homeInFront && facts.homeOnly && facts.selection != DreamSelection.OURS) idleDelayMs(facts.timeoutMs) else null

    /** The value of the «Заставка» row of Настройки; [scene] is the name of the chosen scene. */
    fun summary(facts: SaverFacts, scene: String): String = when (status(facts)) {
        SaverStatus.OFF -> "Выключена"
        SaverStatus.HOME_ONLY -> "Только на Home · $scene"
        SaverStatus.EVERYWHERE -> "Включена · $scene"
        SaverStatus.LOST -> "Выбрана другая заставка"
    }

    fun stateLine(facts: SaverFacts): String = when (status(facts)) {
        SaverStatus.OFF -> "Выключена."
        SaverStatus.HOME_ONLY ->
            "Заставка появляется через ${duration(idleDelayMs(facts.timeoutMs))} на главном экране; поверх приложений её нет."
        SaverStatus.EVERYWHERE ->
            "Включена везде. Запускается, когда проектор простаивает ${duration(facts.timeoutMs)} (задаётся системой)."
        SaverStatus.LOST -> "Система не запускает заставку Halo TV: выбрана другая или компонент не найден."
    }

    private fun duration(ms: Long): String {
        val seconds = ms / 1000
        val minutes = seconds / 60
        val rest = seconds % 60
        return when {
            minutes == 0L -> "$rest с"
            rest == 0L -> "$minutes мин"
            else -> "$minutes мин $rest с"
        }
    }
}
