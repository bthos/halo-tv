package dev.xgimitv.home.ui

import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.core.home.AppItem
import dev.xgimitv.home.core.home.AppOrder
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.text.RuText
import java.time.ZoneId

/** S3 Приложения: every installed app in the order [dev.xgimitv.home.core.home.AppGrid] ranked at the last settle. */
class AppsPage(
    private val activity: MainActivity,
    private val ui: Ui,
    private val apps: List<AppItem>,
    order: AppOrder,
    private val rankedAt: Long,
    columns: Int,
    appIcon: (String) -> Drawable?,
) : Page() {
    private val cells = LinkedHashMap<String, View>()
    private var scroller: ScrollView? = null

    override val view: FrameLayout = ui.titled("Приложения")

    init {
        val by = if (order == AppOrder.USAGE) "по использованию" else "по алфавиту"
        view.addView(
            ui.text("$by · ${RuText.clock(rankedAt, ZoneId.systemDefault())}", 24, ui.colors.fg2),
            FrameLayout.LayoutParams(-2, -2, Gravity.END).apply {
                topMargin = ui.px(84)
                marginEnd = ui.px(96)
            },
        )
        if (apps.isEmpty()) {
            view.addView(ui.text("Приложений нет", 40, weight = Weight.STRONG), ui.at(96, 160, 800, Ui.WRAP))
        } else {
            view.addView(grid(columns, appIcon).also { scroller = it }, ui.at(80, 134, 1760, 930))
        }
    }

    override fun read(): Spot = cells.focusedSpot(scroller).copy(order = apps.map { it.id }, orderedAtMs = rankedAt)

    override fun focus(spot: Spot?) {
        val scroller = scroller ?: return
        val target = spot?.let(cells::viewAt) ?: cells.values.first()
        restore(scroller, target, spot)
    }

    private fun grid(columns: Int, appIcon: (String) -> Drawable?): ScrollView {
        val width = (1728 - (columns - 1) * GAP) / columns
        val rows = ui.column().apply { setPadding(ui.px(16), ui.px(16), ui.px(16), ui.px(16)) }
        apps.chunked(columns).forEachIndexed { rowIndex, chunk ->
            val row = ui.row(Gravity.TOP)
            chunk.forEachIndexed { column, app ->
                val index = rowIndex * columns + column
                row.addView(cell(app, index, appIcon), ui.size(width, 200, left = if (column == 0) 0 else GAP))
            }
            rows.addView(row, ui.size(Ui.MATCH, Ui.WRAP, top = if (rowIndex == 0) 0 else GAP))
        }
        return ScrollView(ui.context).apply {
            clipChildren = false
            isVerticalScrollBarEnabled = false
            isFocusable = false
            addView(rows)
        }
    }

    private fun cell(app: AppItem, index: Int, appIcon: (String) -> Drawable?): View = ui.column(Gravity.CENTER).apply {
        setPadding(ui.px(16), ui.px(16), ui.px(16), ui.px(16))
        background = ui.rounded(ui.colors.surface1, Tile.RADIUS)
        addView(ImageView(ui.context).apply { setImageDrawable(appIcon(app.packageName)) }, ui.size(96, 96))
        addView(ui.text(app.label, 28, weight = Weight.STRONG), ui.size(Ui.WRAP, Ui.WRAP, top = 16))
        contentDescription = "${app.label}, ${index + 1} из ${apps.size}"
        setOnClickListener { activity.openApp(app.packageName, app.label) }
        FocusStyle.apply(ui, this, Tile.RADIUS)
        cells[app.id] = this
    }

    private companion object {
        const val GAP = 24
    }
}
