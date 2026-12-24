package dev.xgimitv.home.ui

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.theme.Calibration
import dev.xgimitv.home.core.theme.CalibrationMode
import dev.xgimitv.home.core.theme.CalibrationState
import dev.xgimitv.home.core.theme.WallCalibration
import dev.xgimitv.home.core.theme.WallSetting

/**
 * S5 Калибровка: the nine-square wedge, redrawn at the picked floor. LEFT and RIGHT run along the squares and on to
 * «Не вижу ни одного»; «Готово» appears once something is picked.
 */
class CalibrationPage(
    private val activity: MainActivity,
    mode: CalibrationMode,
    current: WallSetting,
    private val makeUi: (floor: Int) -> Ui,
) : Page() {
    private var state: CalibrationState = Calibration.start(mode, current)
    private val firstRun = mode == CalibrationMode.FIRST_RUN

    private val squares = ArrayList<View>(WallCalibration.SQUARES)
    private lateinit var none: View
    private var done: View? = null

    override val view = FrameLayout(activity).apply { clipChildren = false }

    init {
        draw()
    }

    override fun read(): Spot {
        val id = when {
            done?.isFocused == true -> DONE
            none.isFocused -> NONE
            else -> SQUARE
        }
        return Spot(id = id, index = state.cursor, picked = state.picked)
    }

    /** Only the state of the screen: nothing the user did not confirm is stored (AC-18). */
    override fun focus(spot: Spot?) {
        if (spot?.id == null) return focusCursor()
        state = state.copy(
            cursor = spot.index.coerceIn(1, WallCalibration.NONE_VISIBLE),
            picked = spot.picked?.takeIf { it in 1..WallCalibration.NONE_VISIBLE },
        )
        draw()
        when (spot.id) {
            DONE -> done?.requestFocus() ?: focusCursor()
            NONE -> none.requestFocus()
            else -> focusCursor()
        }
    }

    override fun onKey(code: Int): Boolean {
        val onDone = done?.isFocused == true
        val onSquare = squares.any { it.isFocused }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> when {
                onSquare -> moveTo(-1)
                none.isFocused -> done?.requestFocus() ?: moveTo(-1)
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> when {
                onSquare -> moveTo(1)
                onDone -> moveTo(WallCalibration.NONE_VISIBLE - state.cursor)
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (onSquare) {
                done?.requestFocus() ?: moveTo(WallCalibration.NONE_VISIBLE - state.cursor)
            }
            KeyEvent.KEYCODE_DPAD_UP -> if (!onSquare) {
                val back = state.picked?.takeIf { it <= WallCalibration.SQUARES } ?: WallCalibration.SQUARES
                moveTo(back - state.cursor)
            }
        }
        return true
    }

    override fun onBack(): Boolean {
        activity.leaveCalibration(Calibration.back(state))
        return true
    }

    private fun moveTo(delta: Int) {
        state = Calibration.moveCursor(state, delta)
        focusCursor()
    }

    private fun focusCursor() {
        if (state.cursor == WallCalibration.NONE_VISIBLE) none.requestFocus() else squares[state.cursor - 1].requestFocus()
    }

    private fun pick(cursor: Int) {
        state = Calibration.pick(state.copy(cursor = cursor))
        draw()
        done?.requestFocus()
    }

    private fun draw() {
        val ui = makeUi(Calibration.previewFloor(state))
        squares.clear()
        done = null
        val screen = ui.screen()
        if (firstRun) screen.addView(ui.text("Первый запуск · шаг 1 из 3", 24, ui.colors.fg2), ui.at(96, 188, 800, Ui.WRAP))
        screen.addView(
            ui.text(if (firstRun) "Настроим под вашу стену" else "Калибровка стены", 52, weight = Weight.DISPLAY, lineHeight = 1.15f),
            ui.at(96, 224, 1500, Ui.WRAP),
        )
        screen.addView(
            ui.text(
                "Проектор не умеет показывать чёрный, поэтому тёмные оттенки на стене сливаются. " +
                    "Мы запомним, какие вы различаете.",
                28,
                ui.colors.fg2,
                lines = 3,
            ),
            ui.at(96, 298, 800, Ui.WRAP),
        )
        screen.addView(wedge(ui), ui.at(96, 440, 1728, 220))
        Calibration.hint(state)?.let {
            screen.addView(ui.text(it, 28, lines = 2), ui.at(96, 718, 800, Ui.WRAP))
        }
        screen.addView(buttons(ui), ui.at(96, 820, 1728, 72))
        view.removeAllViews()
        view.addView(screen)
    }

    private fun wedge(ui: Ui): View = ui.row(Gravity.TOP).apply {
        for (square in 1..WallCalibration.SQUARES) {
            val box = ui.frame().apply {
                val end = ui.px(20).toFloat()
                val left = if (square == 1) end else 0f
                val right = if (square == WallCalibration.SQUARES) end else 0f
                background = GradientDrawable().apply {
                    setColor(ui.colors.wedge[square - 1])
                    cornerRadii = floatArrayOf(left, left, right, right, right, right, left, left)
                }
                addView(
                    ui.text(square.toString(), 24, ui.colors.fg2),
                    FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ui.px(16) },
                )
                if (state.picked == square) {
                    addView(
                        View(ui.context).apply { background = ui.rounded(ui.colors.accent, 999) },
                        FrameLayout.LayoutParams(ui.px(18), ui.px(18), Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                            .apply { topMargin = ui.px(16) },
                    )
                }
                contentDescription = "Квадрат $square из ${WallCalibration.SQUARES}" + if (state.picked == square) ", выбран" else ""
                setOnClickListener { pick(square) }
            }
            FocusStyle.apply(ui, box, if (square == 1 || square == WallCalibration.SQUARES) 20 else 0, scale = false, inside = true) {
                if (it) state = state.copy(cursor = square)
            }
            squares += box
            addView(box, ui.size(192, 220))
        }
    }

    private fun buttons(ui: Ui): View = ui.row().apply {
        if (Calibration.canFinish(state)) {
            val button = Button(ui, "Готово", primary = true)
            FocusStyle.apply(ui, button.view, Button.RADIUS)
            button.view.setOnClickListener { activity.finishCalibration(Calibration.finish(state)) }
            done = button.view
            addView(button.view, ui.size(Ui.WRAP, 72))
        }
        val noneButton = Button(ui, "Не вижу ни одного")
        FocusStyle.apply(ui, noneButton.view, Button.RADIUS) { if (it) state = state.copy(cursor = WallCalibration.NONE_VISIBLE) }
        noneButton.view.setOnClickListener { pick(WallCalibration.NONE_VISIBLE) }
        none = noneButton.view
        addView(noneButton.view, ui.size(Ui.WRAP, 72, left = if (done == null) 0 else 24))
        state.picked?.let { picked ->
            val chosen = if (picked == WallCalibration.NONE_VISIBLE) "не вижу ни одного" else "$picked из ${WallCalibration.SQUARES}"
            addView(
                ui.text("Выбрано: $chosen · стена: уровень ${WallSetting(picked).floor} из 5", 24, ui.colors.fg2),
                ui.size(Ui.WRAP, Ui.WRAP, left = 16),
            )
        }
    }

    private companion object {
        const val DONE = "done"
        const val NONE = "none"
        const val SQUARE = "square"
    }
}
