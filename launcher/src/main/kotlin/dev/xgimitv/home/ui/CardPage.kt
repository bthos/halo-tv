package dev.xgimitv.home.ui

import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.rtve.RtveLinks
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.TitleSource
import dev.xgimitv.home.core.text.RuText
import dev.xgimitv.home.data.TitleDetails

/** S8 Карточка: what one title offers. TMDB titles get a trailer and providers, RTVE titles open in RTVE Play. */
class CardPage(private val activity: MainActivity, private val ui: Ui, private val title: ShelfTitle) : Page() {
    private val shelf = activity.app.shelf
    private val buttons = ui.row()
    private val more = ui.column()
    private var left = false
    private var primary: Button? = null
    private val targets = LinkedHashMap<String, View>()

    /** True until the trailer and the providers are on the card. */
    private var waiting = title.source == TitleSource.TMDB

    override val view: FrameLayout = ui.screen()

    init {
        view.addView(
            ui.frame().apply {
                background = ui.rounded(ui.colors.surface1, Tile.RADIUS)
                addView(ui.posterImage(activity.app.posters, title.posterUrl, 360, 540), FrameLayout.LayoutParams(-1, -1))
            },
            ui.at(96, 270, 360, 540),
        )
        view.addView(body(), ui.at(504, 270, 1320, Ui.WRAP))
        if (title.source == TitleSource.TMDB) {
            // No request goes out before the card is on screen.
            view.afterFirstFrame {
                if (!left) shelf.details(title, activity.installedPackages()) { if (!left) show(it) }
            }
        }
    }

    override fun read(): Spot = targets.focusedSpot()

    override fun focus(spot: Spot?) {
        val named = spot?.id?.let(targets::get)
        if (named != null) {
            named.requestFocus()
            return
        }
        primary?.view?.requestFocus()
        if (waiting && spot?.id != null) pending = spot
    }

    override fun dispose() {
        left = true
    }

    private fun body(): LinearLayout = ui.column().apply {
        addView(ui.text(title.name, 52, weight = Weight.DISPLAY, lines = 2, lineHeight = 1.15f))
        val seasons = title.seasons?.let { RuText.count(it, "сезон", "сезона", "сезонов") }
        val meta = listOfNotNull(
            kindName(title.kind),
            title.year?.toString(),
            title.rating?.let { "★ %.1f".format(it) },
            seasons,
            title.ageLabel,
            title.genres.takeIf { it.isNotEmpty() }?.joinToString(", ")?.lowercase(),
        ).joinToString(" · ")
        addView(ui.text(meta, 28, ui.colors.fg2, lines = 2), ui.size(Ui.MATCH, Ui.WRAP, top = 16))
        if (title.expiring) {
            addView(
                ui.text(EXPIRING, 24, weight = Weight.STRONG).apply {
                    setPadding(ui.px(12), ui.px(6), ui.px(12), ui.px(6))
                    background = ui.rounded(ui.colors.surface3, 12)
                },
                ui.size(Ui.WRAP, Ui.WRAP, top = 16),
            )
        }
        actions()
        addView(buttons, ui.size(Ui.WRAP, Ui.WRAP, top = 32))
        addView(more, ui.size(Ui.MATCH, Ui.WRAP))
        addView(ui.text("Источник: ${sourceName(title.source)}", 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, top = 24))
    }

    private fun add(id: String, button: Button) {
        targets[id] = button.view
        buttons.addView(button.view, ui.size(Ui.WRAP, 72, left = if (buttons.childCount == 0) 0 else 16))
    }

    private fun listed(): Boolean = shelf.store.watchlist.any { it.title.key == title.key }

    private fun listLabel(): String = if (listed()) "Убрать из списка" else "В мой список"

    private fun actions() {
        val rtve = title.source == TitleSource.RTVE
        if (rtve) {
            val installed = RtveLinks.PACKAGE in activity.installedPackages()
            val open = ui.action(
                if (installed) "Открыть в RTVE Play" else "Нужно приложение RTVE Play",
                R.drawable.ic_play,
                primary = true,
            ) { RtveLinks.of(title)?.let { link -> activity.openTitleLink(title, link) } }
            primary = open
            add(OPEN, open)
        }
        val list = ui.action(listLabel(), R.drawable.ic_bookmark) {
            activity.toggleWatch(title)
            it.set(listLabel(), R.drawable.ic_bookmark)
        }
        if (primary == null) primary = list
        add(LIST, list)
    }

    /** Arrives after the card is drawn; new buttons go after the ones that are there, so focus does not move. */
    private fun show(details: TitleDetails) {
        details.trailerKey?.let { key ->
            add(TRAILER, ui.action("Трейлер", R.drawable.ic_play) { activity.openTrailer(title, key) })
        }
        if (details.providers.isNotEmpty()) providers(details)
        waiting = false
        pending?.let(targets::viewAt)?.requestFocus()
        pending = null
    }

    private fun providers(details: TitleDetails) {
        val launchable = details.providers.filter { it.launchable }
        if (launchable.isNotEmpty()) {
            val row = ui.row()
            launchable.take(4).forEachIndexed { index, provider ->
                val button = ui.action("Открыть ${provider.name}") { activity.openProvider(title, provider) }
                targets["provider:${provider.name}"] = button.view
                row.addView(button.view, ui.size(Ui.WRAP, 72, left = if (index == 0) 0 else 16))
            }
            more.addView(row, ui.size(Ui.WRAP, Ui.WRAP, top = 24))
        }
        val others = details.providers.filterNot { it.launchable }
        if (others.isNotEmpty()) {
            val names = others.joinToString(", ") { it.name }
            more.addView(
                ui.text("Ещё доступно: $names — приложение не установлено", 24, ui.colors.fg2, lines = 3),
                ui.size(Ui.MATCH, Ui.WRAP, top = 24),
            )
        }
        more.addView(ui.text("Где смотреть — данные JustWatch.", 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, top = 16))
    }

    private companion object {
        const val OPEN = "open"
        const val LIST = "list"
        const val TRAILER = "trailer"
    }
}
