package dev.xgimitv.home.core.theme

/**
 * What the wall calibration produced: [square] is the first square of the nine-step wedge the user could tell from
 * the wall (1..9), or [WallCalibration.NONE_VISIBLE] (10) for "I see none"; null means never calibrated.
 */
data class WallSetting(val square: Int? = null) {
    init {
        require(square == null || square in 1..WallCalibration.NONE_VISIBLE) { "square must be 1..${WallCalibration.NONE_VISIBLE}, was $square" }
    }

    /** The contrast floor 1..5 the theme engine uses; an uncalibrated wall uses [WallCalibration.DEFAULT_FLOOR]. */
    val floor: Int
        get() {
            val s = square ?: return WallCalibration.DEFAULT_FLOOR
            return if (s == WallCalibration.NONE_VISIBLE) ThemeEngine.FLOORS.last else WallCalibration.floorForSquare(s)
        }

    val calibrated: Boolean get() = square != null

    companion object {
        val UNSET = WallSetting(null)
    }
}

object WallCalibration {
    const val SQUARES = 9
    const val NONE_VISIBLE = 10
    const val DEFAULT_FLOOR = 3

    /**
     * Squares 1..9 map to floor `ceil(k / 2)`: 1-2 -> 1, 3-4 -> 2, ..., 9 -> 5. The mapping is not yet measured on the
     * projector (DD-002); this pins today's rule so a change is deliberate.
     */
    fun floorForSquare(square: Int): Int {
        require(square in 1..SQUARES) { "square must be 1..$SQUARES, was $square" }
        return (square + 1) / 2
    }

    /** The Настройки row. */
    fun summary(setting: WallSetting): String =
        if (setting.calibrated) "уровень ${setting.floor} из ${ThemeEngine.FLOORS.last} · пройти заново" else "не настроена · пройти"
}

enum class CalibrationMode { FIRST_RUN, RECALIBRATE }

/** [cursor] runs over the nine squares and the «Не вижу ни одного» button (10); [picked] is the chosen one, if any. */
data class CalibrationState(val mode: CalibrationMode, val cursor: Int, val picked: Int?, val current: WallSetting)

/** S5 Калибровка as pure transitions: the screen renders [previewFloor] live and shows «Готово» when [canFinish]. */
object Calibration {
    fun start(mode: CalibrationMode, current: WallSetting): CalibrationState = when (mode) {
        CalibrationMode.FIRST_RUN -> CalibrationState(mode, cursor = 1, picked = null, current = current)
        CalibrationMode.RECALIBRATE -> CalibrationState(mode, cursor = current.square ?: 1, picked = current.square, current = current)
    }

    /** One step along the squares and the none button; no wrap. */
    fun moveCursor(state: CalibrationState, delta: Int): CalibrationState =
        state.copy(cursor = (state.cursor + delta).coerceIn(1, WallCalibration.NONE_VISIBLE))

    /** OK on the cursor; picking again at any time changes the choice. */
    fun pick(state: CalibrationState): CalibrationState = state.copy(picked = state.cursor)

    /** The floor the screen is drawn at right now: the picked square's, or the saved one while nothing is picked. */
    fun previewFloor(state: CalibrationState): Int = state.picked?.let { WallSetting(it).floor } ?: state.current.floor

    fun canFinish(state: CalibrationState): Boolean = state.picked != null

    /** Done: keeps the picked square; with nothing picked, nothing changes. */
    fun finish(state: CalibrationState): WallSetting = state.picked?.let { WallSetting(it) } ?: state.current

    /** BACK: first run skips (uncalibrated, floor 3) whatever was picked; recalibrate keeps the old value. */
    fun back(state: CalibrationState): WallSetting = when (state.mode) {
        CalibrationMode.FIRST_RUN -> WallSetting.UNSET
        CalibrationMode.RECALIBRATE -> state.current
    }

    /** The line under the wedge: the instruction until a square is picked, a how-to after «none visible», nothing after a real pick. */
    fun hint(state: CalibrationState): String? = when (state.picked) {
        null -> "Выберите первый квадрат, который отличается от стены"
        WallCalibration.NONE_VISIBLE -> "Уменьшите свет в комнате или яркость, затем пройдите заново"
        else -> null
    }
}
