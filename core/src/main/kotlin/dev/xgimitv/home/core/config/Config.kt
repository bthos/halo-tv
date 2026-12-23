package dev.xgimitv.home.core.config

import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.screensaver.ScreensaverSettings

/** The owner's `config.json`, already checked: whatever it held, Home can be built from this. */
data class Config(
    val dock: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val renames: Map<String, String> = emptyMap(),
    val columns: Int = ConfigParser.DEFAULT_COLUMNS,
    val openOnStart: LaunchAction? = null,
    val shelf: ShelfConfig = ShelfConfig(),
    val screensaver: ScreensaverSettings = ScreensaverSettings(),
)

sealed interface ConfigResult {
    /** [warnings] name every value that was ignored or replaced by a default. */
    data class Valid(val config: Config, val warnings: List<String>) : ConfigResult

    data class Invalid(val reason: String) : ConfigResult
}
