package dev.xgimitv.home.ui

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.home.Row
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.home.find
import dev.xgimitv.home.core.rtve.LiveChannel
import dev.xgimitv.home.core.rtve.LiveView
import dev.xgimitv.home.core.rtve.RtveLinks
import dev.xgimitv.home.core.shelf.FeedKind
import dev.xgimitv.home.core.shelf.SearchState
import dev.xgimitv.home.core.text.RuText
import java.time.ZoneId

/** S11 RTVE: what is on now, the catalogue rows and the search. Channel rows never move under focus. */
class RtvePage(private val activity: MainActivity, private val ui: Ui) : Page() {
    private val shelf = activity.app.shelf
    private val content = ui.column()
    private val scroller = ui.scroller(content)
    private val targets = LinkedHashMap<String, View>()

    /** The ids of [targets] by the row they are in, top to bottom. */
    private val lines = LinkedHashMap<String, ArrayList<String>>()

    /** The horizontally scrolled rows, by row. */
    private val strips = LinkedHashMap<String, HorizontalScrollView>()
    private var channelRows: List<ChannelRow> = emptyList()
    private var catalogueShown = false
    /** After «Ещё»: the index of the first newly shown result, which takes the focus. */
    private var focusFrom: Int? = null

    override val view: FrameLayout = ui.titled("RTVE")
    private val header = ui.headerRight(view)

    init {
        view.addView(scroller, ui.at(64, 126, 1792, 954))
        fill()
    }

    override fun read(): Spot {
        val id = targets.entries.firstOrNull { it.value.isFocused }?.key ?: return Spot()
        val rows = rows()
        val at = rows.indexOfFirst { id in it.ids }
        val row = rows[at]
        val item = targets.getValue(id)
        return Spot(
            id = id,
            row = row.key,
            rowIndex = at,
            index = row.ids.indexOf(id),
            offset = scroller.offsetOf(item),
            offsetX = strips[row.key]?.let { item.leftIn(it) - it.scrollX } ?: 0,
            scrollX = strips.filterKeys { it != row.key }.mapValues { it.value.scrollX },
        )
    }

    override fun focus(spot: Spot?) {
        val rows = rows()
        val place = spot?.find(rows)
        if (spot == null || place == null) {
            targets.values.firstOrNull()?.requestFocus()
            return
        }
        val row = rows[place.row]
        val target = targets.getValue(row.ids[place.index])
        target.requestFocus()
        scrollBeforeDraw(spot) {
            spot.scrollX.forEach { (key, x) -> strips[key]?.scrollTo(x, 0) }
            strips[row.key]?.let { it.scrollTo(target.leftIn(it) - spot.offsetX, 0) }
            scroller.place(target, spot.offset)
        }
    }

    private fun rows(): List<Row> = lines.map { Row(it.key, it.value) }

    private fun target(row: String, id: String, item: View) {
        targets[id] = item
        lines.getOrPut(row) { ArrayList() } += id
    }

    override fun tick() {
        channelRows.forEach { it.bind() }
    }

    override fun onBack(): Boolean {
        if (activity.search == null) return false
        activity.search = null
        fill()
        targets[SEARCH_ID]?.requestFocus()
        return true
    }

    override fun onShelfChanged(kind: FeedKind) {
        if (activity.search != null) return
        when (kind) {
            FeedKind.NOW_NEXT -> {
                val latest = shelf.lives().associateBy { it.abbr }
                channelRows.forEach { row -> latest[row.channel.abbr]?.let { row.channel = it } }
                tick()
                describe()
            }
            // Catalogue results apply at the next open, unless there is nothing to move.
            FeedKind.CATALOGUE -> if (!catalogueShown) refill() else describe()
            FeedKind.TMDB, FeedKind.PLAYLIST -> Unit
        }
    }

    fun onSearchChanged() {
        refill()
        val index = focusFrom ?: return
        val search = activity.search ?: return
        if (index >= search.shown) return
        search.titles.getOrNull(index)?.let { targets["found:${it.key}"]?.requestFocus() }
        if (!search.loading) focusFrom = null
    }

    private fun refill() {
        val at = spot()
        pending = null
        fill()
        // A new instance: a scroll still waiting from before the rebuild holds removed views and must not run.
        focus(at.copy())
    }

    private fun fill() {
        content.removeAllViews()
        targets.clear()
        lines.clear()
        strips.clear()
        channelRows = emptyList()
        val search = activity.search
        if (search == null) fillLive() else fillSearch(search)
    }

    private fun describe() {
        val at = shelf.store.refreshedAt("lives")
        val now = System.currentTimeMillis()
        val since = at?.let { " · от ${RuText.asOf(it, now, ZoneId.systemDefault())}" }.orEmpty()
        header.text = when {
            !shelf.online() -> "нет сети$since"
            shelf.store.error("lives") != null -> "не отвечает$since"
            at != null -> RuText.updatedAt(at, now, ZoneId.systemDefault())
            else -> ""
        }
    }

    // ---- live and catalogue ----

    private fun fillLive() {
        describe()
        val error = shelf.rtveError()
        val online = shelf.online()
        val rows = shelf.catalogue().filter { it.titles.isNotEmpty() }
        catalogueShown = rows.isNotEmpty()
        if (error != null) {
            failure("RTVE сейчас недоступен", "маршрут: $error", "Повторить")
        } else if (!online && rows.isEmpty()) {
            failure("Нет сети", null, "Обновить")
        }
        content.addView(ui.sectionLabel("Сейчас"), ui.size(Ui.WRAP, Ui.WRAP, top = if (content.childCount == 0) 0 else 24))
        channelRows = shelf.lives().map { ChannelRow(it) }
        channelRows.forEach {
            content.addView(it.view, ui.size(1728, 80, top = LIST_GAP))
            target(LIVE, "ch:${it.channel.abbr}", it.view)
        }
        for (row in rows) {
            content.addView(ui.sectionLabel(row.label), ui.size(Ui.WRAP, Ui.WRAP, top = 24))
            val posters = ui.row(Gravity.TOP).apply { setPadding(ui.px(FOCUS_ROOM), ui.px(24), ui.px(FOCUS_ROOM), ui.px(24)) }
            row.titles.forEachIndexed { index, title ->
                val id = "${row.label}:${title.key}"
                val card = ui.poster(activity.app.posters, title, "${index + 1} из ${row.titles.size}") {
                    activity.openTitle(title)
                }
                // A row ends where it ends: focus must not jump diagonally into another row.
                card.id = View.generateViewId()
                if (index == 0) card.nextFocusLeftId = card.id
                if (index == row.titles.lastIndex) card.nextFocusRightId = card.id
                target(row.label, id, card)
                posters.addView(card, ui.size(POSTER_WIDTH, POSTER_HEIGHT, left = if (index == 0) 0 else POSTER_GAP))
            }
            val strip = ui.strip(posters)
            strips[row.label] = strip
            content.addView(strip, ui.size(1792, Ui.WRAP).apply { leftMargin = -ui.px(FOCUS_ROOM) })
        }
        // Only while a fetch is running: an empty catalogue is an answer too.
        if (rows.isEmpty() && shelf.refreshing(FeedKind.CATALOGUE)) {
            content.addView(ui.sectionLabel("Загружаю каталог"), ui.size(Ui.WRAP, Ui.WRAP, top = 24))
            val placeholders = ui.column()
            ui.grid(placeholders, List(PER_ROW) { ui.flatCard("Загружаю") })
            content.addView(placeholders, ui.size(Ui.WRAP, Ui.WRAP, top = 24))
        }
        val find = ui.action("Найти по названию", R.drawable.ic_search) { activity.openSearch() }
        target(SEARCH_ID, SEARCH_ID, find.view)
        content.addView(find.view, ui.size(Ui.WRAP, 72, top = 24))
    }

    private fun failure(title: String, line: String?, button: String) {
        val retry = ui.action(button) {
            activity.refreshShelf(FeedKind.NOW_NEXT, force = true)
            activity.refreshShelf(FeedKind.CATALOGUE, force = true)
        }
        target(RETRY, RETRY, retry.view)
        content.addView(ui.notice(title, line, R.drawable.ic_cloud_off, retry), ui.size(1728, Ui.WRAP))
    }

    private inner class ChannelRow(var channel: LiveChannel) {
        private val name = ui.text("", 32, weight = Weight.STRONG)
        private val programme = ui.text("", 28, weight = Weight.STRONG)
        private val mark = ui.icon(R.drawable.ic_info, 24, ui.colors.warn)
        private val until = ui.text("", 24, ui.colors.fg2)
        private val track = ui.frame().apply { background = ui.rounded(ui.colors.surface3, 8) }
        private val fill = View(ui.context).apply { background = ui.rounded(ui.colors.accent, 8) }
        private val next = ui.text("", 24, ui.colors.fg2)

        /** OK was pressed without RTVE Play: the row says so, and the next OK opens the store (AC-18). */
        private var askingForApp = false

        val view: View = ui.row().apply {
            setPadding(ui.px(32), 0, ui.px(32), 0)
            background = ui.rounded(ui.colors.surface1, 20)
            addView(name, ui.size(240, Ui.WRAP))
            addView(programme, ui.size(440, Ui.WRAP, left = 24))
            addView(
                ui.row().apply {
                    addView(mark)
                    addView(until, ui.size(Ui.WRAP, Ui.WRAP, left = 8))
                },
                ui.size(280, Ui.WRAP, left = 24),
            )
            track.addView(fill, FrameLayout.LayoutParams(0, -1))
            addView(track, ui.size(160, 8, left = 16))
            addView(next, ui.size(0, Ui.WRAP, left = 24, weight = 1f))
            setOnClickListener { open() }
        }

        init {
            FocusStyle.apply(ui, view, 20, scale = false) { focused ->
                if (!focused && askingForApp) {
                    askingForApp = false
                    bind()
                }
            }
            bind()
        }

        private fun open() {
            if (askingForApp || RtveLinks.PACKAGE in activity.installedPackages()) {
                activity.openLive(channel)
            } else {
                askingForApp = true
                bind()
                view.announceForAccessibility(view.contentDescription)
            }
        }

        fun bind() {
            val zone = ZoneId.systemDefault()
            val now = System.currentTimeMillis()
            val state = LiveView.of(channel, now)
            name.text = channel.name
            var end = ""
            var after = ""
            var progress: Float? = null
            when (state) {
                is LiveView.OnAir -> {
                    programme.text = state.title
                    end = "до ${RuText.clock(state.endMs, zone)}"
                    progress = state.progress
                    val scheduled = channel.now?.let { now >= it.endMs } == true
                    after = if (scheduled) {
                        "по расписанию"
                    } else {
                        state.next?.let { "дальше ${RuText.clock(it.startMs, zone)} ${it.title}" }.orEmpty()
                    }
                }
                is LiveView.MayHaveChanged -> {
                    programme.text = state.lastTitle
                    end = "могло измениться"
                }
                LiveView.Unknown -> {
                    // Only while a fetch runs: with music playing none is started on open.
                    val coming = shelf.refreshing(FeedKind.NOW_NEXT) && shelf.online() && shelf.store.error("lives") == null
                    programme.text = if (coming) "Загружаю" else ""
                }
            }
            if (askingForApp) {
                programme.text = "Нужно приложение RTVE Play"
                end = ""
                progress = null
                after = "OK — открыть Play Маркет"
            }
            mark.visibility = if (state is LiveView.MayHaveChanged && !askingForApp) View.VISIBLE else View.GONE
            until.text = end
            track.visibility = if (progress == null) View.INVISIBLE else View.VISIBLE
            fill.layoutParams = fill.layoutParams.apply { width = (ui.px(160) * (progress ?: 0f)).toInt() }
            next.text = after
            view.contentDescription =
                listOf(channel.name, programme.text.toString(), end, after).filter { it.isNotEmpty() }.joinToString(", ")
        }
    }

    // ---- search ----

    private fun fillSearch(search: SearchState) {
        header.text = "поиск: «${search.query}»"
        when {
            search.loading && search.titles.isEmpty() -> state("Ищу…")
            search.failed && search.titles.isEmpty() -> {
                val retry = ui.action("Повторить") { activity.searchMore() }
                target(RETRY, RETRY, retry.view)
                content.addView(ui.notice("Поиск не ответил", icon = R.drawable.ic_cloud_off, buttons = arrayOf(retry)), ui.size(900, Ui.WRAP))
            }
            search.titles.isEmpty() -> state("Ничего не найдено")
            else -> results(search)
        }
    }

    private fun state(value: String) {
        val card = ui.notice(value, "BACK — к каналам")
        card.isFocusable = true
        card.isFocusableInTouchMode = true
        card.defaultFocusHighlightEnabled = false
        target(FOUND, "state", card)
        content.addView(card, ui.size(900, Ui.WRAP))
    }

    private fun results(search: SearchState) {
        content.addView(ui.sectionLabel("Найдено"))
        val shown = search.titles.take(search.shown)
        val cards = shown.mapIndexedTo(ArrayList<View>()) { index, title ->
            val id = "found:${title.key}"
            ui.poster(activity.app.posters, title, "${index + 1} из ${shown.size}") { activity.openTitle(title) }
                .also { target(FOUND, id, it) }
        }
        if (search.shown < search.titles.size || search.hasMore) {
            val value = when {
                search.loading -> "Загружаю"
                search.failed -> "Не ответил · OK — повторить"
                else -> "Ещё"
            }
            val more = ui.flatCard(value)
            FocusStyle.apply(ui, more, Tile.RADIUS)
            more.contentDescription = value
            more.setOnClickListener {
                focusFrom = search.shown
                activity.searchMore()
            }
            target(FOUND, "more", more)
            cards += more
        }
        val grid = ui.column()
        ui.grid(grid, cards)
        content.addView(grid, ui.size(Ui.WRAP, Ui.WRAP, top = 24))
    }

    private companion object {
        const val SEARCH_ID = "search"
        const val LIVE = "live"
        const val FOUND = "found"
        const val RETRY = "retry"
    }
}
