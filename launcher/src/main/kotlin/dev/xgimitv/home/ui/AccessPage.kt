package dev.xgimitv.home.ui

import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.system.AccessId
import dev.xgimitv.home.core.system.AccessRow
import dev.xgimitv.home.core.system.AccessRows
import dev.xgimitv.home.core.system.SystemScreen

/** «Доступы»: what each special access gives, whether it is on, and one OK to the system screen that changes it. */
class AccessPage(private val activity: MainActivity, private val ui: Ui, private val firstRun: Boolean) : Page() {
    private val access = activity.app.access
    private var rows = access.rows()
    private val views = rows.associate { it.id to RowView(it.id) }
    private val done = if (firstRun) Button(ui, "Позже", primary = true) else null

    override val view: FrameLayout = if (firstRun) {
        ui.screen().apply {
            addView(ui.text("Первый запуск · шаг 2 из 3", 24, ui.colors.fg2), ui.at(96, 140, 800, Ui.WRAP))
            addView(ui.text("Доступы", 52, weight = Weight.DISPLAY, lineHeight = 1.15f), ui.at(96, 176, 1200, Ui.WRAP))
        }
    } else {
        ui.titled("Доступы")
    }

    init {
        val list = ui.column()
        for (row in rows) {
            list.addView(views.getValue(row.id).view, ui.size(Ui.MATCH, Ui.WRAP, top = if (list.childCount == 0) 0 else 16))
        }
        done?.let {
            FocusStyle.apply(ui, it.view, Button.RADIUS)
            it.view.setOnClickListener { activity.leaveAccess() }
            list.addView(it.view, ui.size(Ui.WRAP, 72, top = 40))
        }
        view.addView(list, ui.at(96, if (firstRun) 280 else 150, 1400, Ui.WRAP))
        bind()
    }

    override fun read(): Spot = targets().focusedSpot()

    override fun focus(spot: Spot?) {
        val named = spot?.id?.let(targets()::get)
        if (named != null) named.requestFocus() else focusOn(rows.firstOrNull { !it.on }?.id)
    }

    /** The rows by access name, then the way out. */
    private fun targets(): Map<String, View> =
        rows.associate { it.id.name to views.getValue(it.id).view as View } + listOfNotNull(done?.let { DONE to it.view })

    override fun onBack(): Boolean {
        if (!firstRun) return false
        activity.leaveAccess()
        return true
    }

    override fun tick() = refresh(null)

    /** Reads the state again; after the screen [opened] led to, focus moves on to what is still off. */
    fun refresh(opened: AccessId?) {
        rows = access.rows()
        bind()
        if (opened != null) focusOn(AccessRows.focusAfter(rows, opened))
    }

    /** Null: everything is on, so the way out, or the first row where there is no button. */
    private fun focusOn(id: AccessId?) {
        val target = id?.let { views.getValue(it).view } ?: done?.view ?: views.values.first().view
        target.requestFocus()
    }

    private fun bind() {
        rows.forEach { views.getValue(it.id).bind(it) }
        done?.set(if (rows.all { it.on }) "Дальше" else "Позже", null)
    }

    private inner class RowView(id: AccessId) {
        private val label = when (id) {
            AccessId.HOME -> "Открывать по кнопке HOME"
            AccessId.MEDIA -> "Показывать, что на паузе"
            AccessId.SCREENSAVER -> "Показывать заставку на простое"
        }
        private val gives = when (id) {
            AccessId.HOME -> "Кнопка HOME и включение проектора открывают Halo TV"
            AccessId.MEDIA ->
                "Главная предложит продолжить то, что стоит на паузе, заставка покажет, что играет. Уведомления не читаются"
            AccessId.SCREENSAVER -> "Заставка Halo TV поверх любого приложения"
        }
        private val check = ui.icon(R.drawable.ic_check, 32, ui.colors.ok)
        private val state: TextView = ui.text("", 28, weight = Weight.STRONG)
        private val how: TextView = ui.text("", 24, ui.colors.fg2, lines = 3)

        val view: LinearLayout = ui.column().apply {
            setPadding(ui.px(32), ui.px(20), ui.px(32), ui.px(20))
            background = ui.rounded(ui.colors.surface1, 20)
            addView(
                ui.row().apply {
                    addView(ui.text(label, 32, weight = Weight.STRONG), ui.size(0, Ui.WRAP, weight = 1f))
                    addView(check)
                    addView(state, ui.size(Ui.WRAP, Ui.WRAP, left = 12))
                    addView(ui.icon(R.drawable.ic_chevron, 28, ui.colors.fg2), ui.size(28, 28, left = 16))
                },
                ui.size(Ui.MATCH, Ui.WRAP),
            )
            addView(ui.text(gives, 24, lines = 2), ui.size(Ui.MATCH, Ui.WRAP, top = 8))
            addView(how, ui.size(Ui.MATCH, Ui.WRAP, top = 8))
        }

        init {
            FocusStyle.apply(ui, view, 20, scale = false)
        }

        fun bind(row: AccessRow) {
            check.visibility = if (row.on) View.VISIBLE else View.GONE
            state.text = if (row.on) "включено" else "выключено"
            state.setTextColor(if (row.on) ui.colors.ok else ui.colors.fg2)
            val screen = access.screen(row)
            how.text = when {
                row.stuck -> if (screen == SystemScreen.SETTINGS) "$STUCK. ${menuPath(row)}" else STUCK
                screen != SystemScreen.SETTINGS -> onScreen(screen, row.on)
                else -> (if (row.on) "Отключить там же. " else "") + menuPath(row)
            }
            view.contentDescription = listOf(label, state.text, gives, how.text).joinToString(", ")
            view.setOnClickListener { activity.openAccess(row, screen) }
        }
    }

    companion object {
        private const val DONE = "done"
        private const val STUCK =
            "В настройках переключатель включён, но служба не работает: выключите и включите её ещё раз"

        /**
         * The whole way from Android Settings, for a device that lacks the direct screen [row] asks for first. Android
         * TV's own names come first, since that is what its menus say, with Russian in brackets.
         */
        fun menuPath(row: AccessRow): String = "Путь в настройках Android: " + when (row.screens.first()) {
            SystemScreen.ACCESSIBILITY ->
                "Device Preferences (Настройки устройства) → Accessibility (Спец. возможности, ближе к концу списка) → раздел Services → Halo TV"
            SystemScreen.NOTIFICATION_ACCESS ->
                "Apps (Приложения) → Special app access (Специальный доступ) → Notification access (Уведомления) → Halo TV"
            else -> "Apps (Приложения) → Default apps (По умолчанию) → Home (Главный экран) → Halo TV"
        }

        private fun onScreen(screen: SystemScreen, on: Boolean): String = when (screen) {
            SystemScreen.HOME_ROLE -> "OK — Android спросит, сделать ли Halo TV главным экраном"
            SystemScreen.HOME_CHOOSER -> if (on) {
                "Отключить: выберите там другой главный экран"
            } else {
                "В открывшемся списке главных экранов выберите Halo TV"
            }
            SystemScreen.ACCESSIBILITY -> if (on) {
                "Отключить: в специальных возможностях Halo TV → выключить"
            } else {
                "В специальных возможностях выберите Halo TV и включите"
            }
            SystemScreen.NOTIFICATION_ACCESS -> if (on) {
                "Отключить: в доступе к уведомлениям Halo TV → выключить"
            } else {
                "В доступе к уведомлениям включите Halo TV"
            }
            SystemScreen.SCREENSAVER -> if (on) {
                "Отключить: выберите там другую заставку или выключите её"
            } else {
                "В открывшемся списке заставок выберите Halo TV"
            }
            SystemScreen.SETTINGS -> error("the fallback has its own text")
        }
    }
}
