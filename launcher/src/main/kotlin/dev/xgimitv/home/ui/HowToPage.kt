package dev.xgimitv.home.ui

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.core.home.Spot

/** S6 Как управлять: the Compass drawn once as the cross with its four meanings. */
class HowToPage(private val activity: MainActivity, private val ui: Ui, private val firstRun: Boolean) : Page() {
    private val done = Button(ui, "Готово", primary = true)

    override val view: FrameLayout = ui.screen().apply {
        if (firstRun) addView(ui.text("Первый запуск · шаг 3 из 3", 24, ui.colors.fg2), ui.at(96, 140, 800, Ui.WRAP))
        addView(ui.text("Как управлять", 52, weight = Weight.DISPLAY, lineHeight = 1.15f), ui.at(96, 176, 1200, Ui.WRAP))
        addView(zone("↑", "Статус", "журнал, микрофон, связь"), ui.at(700, 264, 520, 124))
        addView(zone("←", "Комната", "входы, свет, сцены"), ui.at(96, 452, 580, 124))
        addView(centre(), ui.at(700, 414, 520, 200))
        addView(zone("→", "Полка", "продолжить, список, тренды, каналы"), ui.at(1244, 452, 580, 124))
        addView(zone("↓", "Приложения", "закреплённые, все, настройки"), ui.at(700, 640, 520, 124))
        addView(
            ui.text("Из центра одна кнопка до любой зоны, обратно тоже одна.", 32, ui.colors.fg2),
            ui.at(96, 800, 1500, Ui.WRAP),
        )
        addView(done.view, FrameLayout.LayoutParams(-2, ui.px(72)).apply {
            leftMargin = ui.px(96)
            topMargin = ui.px(880)
        })
    }

    init {
        FocusStyle.apply(ui, done.view, Button.RADIUS)
        done.view.setOnClickListener { activity.leaveHowTo() }
    }

    override fun focus(spot: Spot?) {
        done.view.requestFocus()
    }

    override fun onBack(): Boolean {
        activity.leaveHowTo()
        return true
    }

    private fun zone(arrow: String, name: String, contents: String): View = ui.row().apply {
        setPadding(ui.px(32), ui.px(16), ui.px(24), ui.px(16))
        background = ui.rounded(ui.colors.surface2, 28)
        addView(ui.text(arrow, 52, weight = Weight.DISPLAY, lineHeight = 1f))
        addView(
            ui.column().apply {
                addView(ui.text(name, 40, weight = Weight.STRONG, lineHeight = 1.15f))
                addView(ui.text(contents, 24, ui.colors.fg2))
            },
            ui.size(Ui.WRAP, Ui.WRAP, left = 24),
        )
    }

    private fun centre(): View = ui.column(Gravity.CENTER).apply {
        background = ui.rounded(ui.colors.accentSurface, 28)
        addView(ui.text("Главная", 40, weight = Weight.DISPLAY, lineHeight = 1.15f), ui.size(Ui.WRAP, Ui.WRAP))
        addView(ui.text("предложение на сейчас", 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, top = 8))
    }
}
