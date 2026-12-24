package dev.xgimitv.home.ui

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.confirm.ArmedConfirm
import dev.xgimitv.home.core.confirm.ConfirmPolicy
import dev.xgimitv.home.core.confirm.HoldToRemove
import dev.xgimitv.home.core.home.Announcement
import dev.xgimitv.home.core.home.AppItem
import dev.xgimitv.home.core.home.BackResult
import dev.xgimitv.home.core.home.ContentItem
import dev.xgimitv.home.core.home.ContentKind
import dev.xgimitv.home.core.home.Endcap
import dev.xgimitv.home.core.home.EndcapItem
import dev.xgimitv.home.core.home.Focus
import dev.xgimitv.home.core.home.HaTileItem
import dev.xgimitv.home.core.home.HomeFocus
import dev.xgimitv.home.core.home.HomeItem
import dev.xgimitv.home.core.home.HomeModel
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.home.InfoItem
import dev.xgimitv.home.core.home.InputItem
import dev.xgimitv.home.core.home.Key
import dev.xgimitv.home.core.home.TileState
import dev.xgimitv.home.core.home.TileStatus
import dev.xgimitv.home.core.home.Viewport
import dev.xgimitv.home.core.home.Zone
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.status.ChipId
import dev.xgimitv.home.core.status.ChipTone
import dev.xgimitv.home.core.status.StatusChip
import dev.xgimitv.home.core.text.RuText
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.Tip
import dev.xgimitv.home.core.tip.TipAction
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * S1, the cross: status strip up, room left, shelf right, apps down, the Tip in the centre. Focus moves only through
 * [HomeFocus]; the zones are built once from [model] and nothing on them moves while the page is visible.
 */
class HomePage(
    private val activity: MainActivity,
    private val ui: Ui,
    var model: HomeModel,
    private val appIcon: (String) -> Drawable?,
    private val inputStatus: (String) -> TileStatus?,
    /** Hold OK on a dock app; null while the dock is the owner's `config.json` list. */
    private val removeFromDock: ((AppItem) -> Unit)?,
) : Page() {
    private val views = HashMap<String, View>()
    private val tiles = HashMap<String, Tile>()
    private var focus: Focus = HomeFocus.hub

    private var armed = ArmedConfirm()
    private var armedId: String? = null
    private val disarmLater = Runnable { disarm() }

    /** A dock tile under a held OK, and what has to be undone when the hold ends. */
    private class Held(val tile: View, val fill: TimedBar, val shrink: ValueAnimator?, val complete: Runnable)

    private val hold = HoldToRemove()
    private var held: Held? = null

    /** The removal question over Home, and the tile it is about; its buttons are «Оставить» and «Убрать». */
    private var question: View? = null
    private var asked: View? = null
    private var answers: List<View> = emptyList()

    private val clock = ui.text("", 40, weight = Weight.DISPLAY)
    private var bigClock: TextView? = null
    private var date: TextView? = null
    private val chips = ui.row()
    private val roomColumn = ui.column()
    private val contentColumn = ui.column()
    private val tipBox: FrameLayout = ui.frame()
    private var tipCard: FrameLayout? = null
    private var clockCard: View? = null
    private var tipButton: Button? = null
    private var rebuildingStrip = false
    private var roomWindow = Viewport.of(model.room.size, COLUMN_ROWS)
    private var contentWindow = Viewport.of(model.content.size, COLUMN_ROWS)

    override val view: FrameLayout = ui.screen().apply {
        addView(
            ui.frame().apply {
                addView(clock, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
                addView(chips, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
            },
            ui.at(96, 54, 1728, 72),
        )
        addView(roomColumn, ui.at(96, 154, 360, 704))
        addView(tipBox, ui.at(504, 346, 912, 416))
        addView(contentColumn, ui.at(1464, 154, 360, 704))
        addView(dock(), ui.at(96, 898, 1728, 128))
    }

    init {
        addTiles(roomColumn, model.room, Zone.ROOM)
        addTiles(contentColumn, model.content, Zone.CONTENT)
        showWindow(roomColumn, roomWindow)
        showWindow(contentColumn, contentWindow)
        renderChips()
        renderTip()
        tick()
    }

    override fun read(): Spot = when (val at = focus) {
        Focus.Tip -> Spot(id = HomeModel.TIP_ID, first = roomWindow.first, contentFirst = contentWindow.first)
        is Focus.In -> Spot(
            model.ids(at.zone).getOrNull(at.index),
            at.zone.name,
            index = at.index,
            first = roomWindow.first,
            contentFirst = contentWindow.first,
        )
    }

    override fun focus(spot: Spot?) {
        if (spot == null) return focusTo(HomeFocus.hub)
        val target = HomeFocus.restore(model, spot)
        // Both columns come back on the same rows, moved only if focus is outside them.
        fun window(zone: Zone, total: Int, first: Int) =
            Viewport.at(total, COLUMN_ROWS, (target as? Focus.In)?.takeIf { it.zone == zone }?.index ?: first, first)
        roomWindow = window(Zone.ROOM, model.room.size, spot.first)
        contentWindow = window(Zone.CONTENT, model.content.size, spot.contentFirst)
        showWindow(roomColumn, roomWindow)
        showWindow(contentColumn, contentWindow)
        focusTo(target)
    }

    override fun onKey(code: Int): Boolean {
        val key = when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> Key.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> Key.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> Key.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> Key.RIGHT
            else -> return false
        }
        if (question != null) {
            // Focus stays in the question.
            if (key == Key.LEFT) answers.first().requestFocus()
            if (key == Key.RIGHT) answers.last().requestFocus()
            return true
        }
        focusTo(HomeFocus.move(model, focus, key))
        return true
    }

    override fun onBack(): Boolean {
        if (question != null) {
            closeQuestion()
            return true
        }
        disarm()
        when (val result = HomeFocus.back(model, focus)) {
            is BackResult.MoveTo -> focusTo(result.focus)
            BackResult.DismissTip -> model.tip?.let { tip ->
                activity.dismissTip(tip)
                model = model.copy(tipHidden = true)
                renderTip()
                focusTo(Focus.Tip)
            }
            BackResult.Nothing -> Unit
        }
        return true
    }

    /** The clock and date. */
    override fun tick() {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val time = RuText.clock(now, zone)
        clock.text = time
        bigClock?.text = time
        date?.let { it.text = DATE.format(Instant.ofEpochMilli(now).atZone(zone)) }
        clockCard?.contentDescription = "$time, ${date?.text}"
    }

    /** The strip is the one part that may change while Home is visible (D-A9). */
    fun refreshStrip(next: List<StatusChip>) {
        if (next == model.strip) return
        val focusedChip = (focus as? Focus.In)?.takeIf { it.zone == Zone.STRIP }?.let(model::idOf)
        model = model.copy(strip = next)
        // Removing a focused chip makes Android hand focus to some other view for a moment; that move is not the user's.
        rebuildingStrip = true
        renderChips()
        rebuildingStrip = false
        if (focusedChip != null) focusTo(model.focusOf(focusedChip) ?: HomeFocus.hub)
    }

    /** True while focus is in the shelf zone: nothing is refreshed under it (AC-1). */
    val shelfFocused: Boolean get() = (focus as? Focus.In)?.zone == Zone.CONTENT

    /** New shelf state, drawn in place; the tiles and their order do not change while Home is visible. */
    fun updateContent(items: List<HomeItem>) {
        if (items.map { it.id } != model.ids(Zone.CONTENT)) return
        model = model.copy(content = items)
        items.forEachIndexed { index, item ->
            val tile = tiles.getValue(item.id)
            tile.icon(icon(item))
            bind(item, index, items.size, Zone.CONTENT, views.getValue(item.id).isFocused)
        }
    }

    /** New input state, drawn in place. */
    fun updateInputs() {
        model.room.forEachIndexed { index, item -> if (item is InputItem) bind(item, index, model.room.size, Zone.ROOM, false) }
    }

    private fun focusTo(next: Focus) {
        // Rows outside a column's window are GONE and refuse focus, so the window moves first.
        if (next is Focus.In && next.zone == Zone.ROOM) {
            roomWindow = roomWindow.moved(next.index - roomWindow.focus)
            showWindow(roomColumn, roomWindow)
        }
        if (next is Focus.In && next.zone == Zone.CONTENT) {
            contentWindow = contentWindow.moved(next.index - contentWindow.focus)
            showWindow(contentColumn, contentWindow)
        }
        views[model.idOf(next)]?.requestFocus()
    }

    private fun focused(id: String) {
        if (rebuildingStrip) return
        focus = model.focusOf(id) ?: return
        if (armedId != null && armedId != id) disarm()
    }

    private fun showWindow(column: LinearLayout, window: Viewport) {
        for (i in 0 until column.childCount) {
            val tile = column.getChildAt(i)
            tile.visibility = if (i in window.visible) View.VISIBLE else View.GONE
            // The gap is between visible tiles only, so a scrolled column ends where an unscrolled one does.
            (tile.layoutParams as LinearLayout.LayoutParams).topMargin = if (i > window.first) ui.px(16) else 0
        }
    }

    // ---- room and shelf ----

    private fun addTiles(column: LinearLayout, items: List<HomeItem>, zone: Zone) {
        items.forEachIndexed { index, item ->
            val info = item is InfoItem && item.status == null
            val tile = Tile(ui, shortLabel(item), icon(item), if (info && shortLabel(item) == item.label) 2 else 1)
            tiles[item.id] = tile
            views[item.id] = tile.view
            bind(item, index, items.size, zone, false)
            FocusStyle.apply(ui, tile.view, Tile.RADIUS) { has ->
                if (has) focused(item.id)
                // D-A7: a setup tile shows how to set it up while it is focused.
                val now = if (zone == Zone.CONTENT) model.content[index] else item
                if (now is ContentItem && now.setup) bind(now, index, items.size, zone, has)
            }
            if (item !is InfoItem) {
                tile.view.setOnClickListener { activate(if (zone == Zone.CONTENT) model.content[index] else item) }
            }
            column.addView(tile.view, ui.size(Ui.MATCH, 128, top = if (index == 0) 0 else 16))
        }
    }

    private fun shortLabel(item: HomeItem): String = when {
        item.id == ROOM_INFO -> "Комната"
        item is ContentItem && item.setup -> "Тренды"
        else -> item.label
    }

    private fun icon(item: HomeItem): Int = when (item) {
        is InputItem -> R.drawable.ic_cable
        is HaTileItem -> R.drawable.ic_lightbulb
        is InfoItem -> R.drawable.ic_house
        is ContentItem -> when {
            item.setup -> R.drawable.ic_key
            item.kind == ContentKind.CONTINUE -> R.drawable.ic_play
            item.kind == ContentKind.WATCHLIST -> R.drawable.ic_bookmark
            item.kind == ContentKind.TRENDING -> R.drawable.ic_trending_up
            item.kind == ContentKind.RTVE -> R.drawable.ic_radio
            item.kind == ContentKind.WINDOW -> R.drawable.ic_window
            else -> R.drawable.ic_tv
        }
        is AppItem, is EndcapItem -> error("dock items are not tiles")
    }

    /** Draws the status line of a room or shelf tile and what a screen reader says for it. */
    private fun bind(item: HomeItem, index: Int, count: Int, zone: Zone, focused: Boolean) {
        val tile = tiles.getValue(item.id)
        var spoken: String? = null
        when (item) {
            is InputItem -> {
                val status = inputStatus(item.input)
                tile.status(status?.text, status?.state ?: TileState.OFF)
                spoken = status?.text
            }
            is HaTileItem ->
                if (item.id == armedId) {
                    tile.status(ArmedConfirm.LABEL, TileState.ARMED, R.drawable.ic_alert)
                    spoken = ArmedConfirm.LABEL
                } else {
                    tile.status(item.status.text, item.status.state)
                    spoken = item.status.text
                }
            is InfoItem -> {
                val status = if (item.id == ROOM_INFO) "не настроена" else item.status
                tile.status(status, icon = R.drawable.ic_info)
                spoken = item.status
            }
            is ContentItem -> {
                when {
                    item.stale -> tile.status(item.status, TileState.STALE, R.drawable.ic_alert)
                    !item.setup -> tile.status(item.status)
                    focused -> tile.status(item.status)
                    else -> tile.status(item.label, icon = R.drawable.ic_info)
                }
                spoken = item.status
            }
            is AppItem, is EndcapItem -> error("dock items are not tiles")
        }
        tile.view.contentDescription = Announcement.of(item.label, spoken, index + 1, count, zone)
    }

    // ---- dock ----

    private fun dock(): LinearLayout = ui.row(Gravity.TOP).apply {
        var index = 0
        for (place in 0 until model.dock.size + model.freeDockPlaces.size) {
            val view = if (place in model.freeDockPlaces) freePlace() else dockTile(model.dock[index], index++)
            addView(view, ui.size(200, 128, left = if (place == 0) 0 else 16))
        }
    }

    private fun freePlace(): View = View(ui.context).apply {
        background = ui.rounded(Color.TRANSPARENT, Tile.RADIUS).apply {
            setStroke(ui.px(2), ui.colors.fg2, ui.px(12).toFloat(), ui.px(8).toFloat())
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun dockTile(item: HomeItem, index: Int): View {
        val endcap = item as? EndcapItem
        val glyph: ImageView = when {
            endcap != null -> ui.icon(if (endcap.kind == Endcap.APPS) R.drawable.ic_grid else R.drawable.ic_settings, 32)
            else -> ImageView(ui.context).apply {
                setImageDrawable(appIcon((item as AppItem).packageName))
                layoutParams = LinearLayout.LayoutParams(ui.px(48), ui.px(48))
            }
        }
        val tile = ui.column().apply {
            setPadding(ui.px(20), ui.px(20), ui.px(20), ui.px(20))
            background = ui.rounded(if (endcap != null) ui.colors.surface2 else ui.colors.surface1, Tile.RADIUS)
            // The glyph is centred in the 48 px box an app icon takes, so labels line up.
            addView(
                ui.row(Gravity.CENTER).apply { addView(glyph) },
                ui.size(48, 48),
            )
            addView(
                ui.text(item.label, 24, weight = Weight.STRONG).apply { ellipsize = TextUtils.TruncateAt.END },
                ui.size(Ui.MATCH, Ui.WRAP, top = 8),
            )
            contentDescription = Announcement.of(item.label, null, index + 1, model.dock.size, Zone.DOCK)
            setOnClickListener { activate(item) }
        }
        views[item.id] = tile
        FocusStyle.apply(ui, tile, Tile.RADIUS) { has -> if (has) focused(item.id) else if (held?.tile === tile) endHold() }
        if (item is AppItem) removeFromDock?.let { remove -> onHoldOk(tile, item, remove) }
        return tile
    }

    /**
     * Hold OK to remove: the tile reacts from the first moment and for as long as the key is down (AC-9). The key is
     * handled here, so the view's own click and long click never fire from the remote.
     */
    private fun onHoldOk(tile: View, item: AppItem, remove: (AppItem) -> Unit) {
        // For an accessibility service's long click; a remote never gets this far.
        tile.setOnLongClickListener {
            removal(tile, item, remove)
            true
        }
        tile.setOnKeyListener { _, code, event ->
            if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER && code != KeyEvent.KEYCODE_NUMPAD_ENTER) {
                return@setOnKeyListener false
            }
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (hold.press(event.repeatCount, event.eventTime)) startHold(tile) { removal(tile, item, remove) }
            } else {
                val open = hold.release(event.eventTime)
                endHold()
                if (open) tile.performClick()
            }
            true
        }
    }

    private fun startHold(tile: View, completed: () -> Unit) {
        val fill = ui.holdBar(Tile.RADIUS, HoldToRemove.HOLD_MS)
        fill.setBounds(0, 0, tile.width, tile.height)
        tile.overlay.add(fill)
        val shrink = if (!ui.animate) {
            null
        } else {
            ValueAnimator.ofFloat(tile.scaleX, HELD_SCALE).apply {
                duration = HoldToRemove.HOLD_MS
                interpolator = LinearInterpolator()
                addUpdateListener {
                    tile.scaleX = it.animatedValue as Float
                    tile.scaleY = tile.scaleX
                }
                start()
            }
        }
        val complete = Runnable {
            if (!hold.complete()) return@Runnable
            endHold()
            // Not when something else has come over Home while the key was down.
            if (tile.isFocused && tile.hasWindowFocus()) completed()
        }
        held = Held(tile, fill, shrink, complete)
        tile.postDelayed(complete, HoldToRemove.HOLD_MS)
    }

    private fun endHold() {
        val current = held ?: return
        held = null
        hold.cancel()
        current.tile.removeCallbacks(current.complete)
        current.tile.overlay.remove(current.fill)
        current.fill.stop()
        current.shrink?.let {
            it.cancel()
            val scale = if (current.tile.isFocused) FocusStyle.SCALE else 1f
            current.tile.animate().scaleX(scale).scaleY(scale).setDuration(FocusStyle.DURATION_MS).start()
        }
    }

    /** A completed hold: removes at once, or asks first (AC-10). */
    private fun removal(tile: View, item: AppItem, remove: (AppItem) -> Unit) {
        if (!activity.app.store.confirmRemoval) return remove(item)
        // The release of the held OK is not a press of «Оставить»: a button clicks only for a press it saw begin.
        val keep = ui.action("Оставить", primary = true) { closeQuestion() }
        val drop = ui.action("Убрать") { remove(item) }
        val card = ui.notice("Убрать «${item.label}» из дока?", "Приложение останется в «Приложениях»", buttons = arrayOf(keep, drop))
        val scrim = ui.frame().apply {
            setBackgroundColor(ui.colors.wall and 0x00FFFFFF or (0xD9 shl 24))
            addView(card, FrameLayout.LayoutParams(ui.px(900), -2, Gravity.CENTER))
        }
        question = scrim
        asked = tile
        answers = listOf(keep.view, drop.view)
        view.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        keep.view.requestFocus()
    }

    private fun closeQuestion() {
        val scrim = question ?: return
        question = null
        // Focus goes back first: removing the focused button would hand it to some other view for a moment.
        asked?.requestFocus()
        asked = null
        answers = emptyList()
        view.removeView(scrim)
    }

    // ---- strip ----

    private fun renderChips() {
        chips.removeAllViews()
        views.keys.removeAll { it.startsWith("chip:") }
        model.strip.forEachIndexed { index, chip ->
            val id = model.ids(Zone.STRIP)[index]
            val ink = when (chip.tone) {
                ChipTone.WARN -> ui.colors.warn
                ChipTone.OK -> ui.colors.ok
                ChipTone.NEUTRAL -> ui.colors.fg1
            }
            val view = ui.row().apply {
                setPadding(ui.px(20), ui.px(8), ui.px(20), ui.px(8))
                background = ui.rounded(ui.colors.surface1, PILL)
                addView(ui.icon(chipIcon(chip.id), 24, ink))
                addView(ui.text(chip.text, 24, ink), ui.size(Ui.WRAP, Ui.WRAP, left = 8))
                contentDescription = Announcement.of(chip.text, null, index + 1, model.strip.size, Zone.STRIP)
                // A live microphone is announced at once, without waiting for focus.
                if (chip.id == ChipId.MIC) accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE
                setOnClickListener { activity.openChip(chip) }
            }
            views[id] = view
            FocusStyle.apply(ui, view, PILL) { has -> if (has) focused(id) }
            chips.addView(view, ui.size(Ui.WRAP, Ui.WRAP, left = if (index == 0) 0 else 16))
        }
    }

    private fun chipIcon(id: ChipId): Int = when (id) {
        ChipId.MIC -> R.drawable.ic_mic
        ChipId.HA_RELINK -> R.drawable.ic_link_off
        ChipId.HA_OFFLINE -> R.drawable.ic_cloud_off
        ChipId.WALL -> R.drawable.ic_sun
        ChipId.LOG -> R.drawable.ic_bell
        ChipId.WARM -> R.drawable.ic_check
    }

    // ---- the Tip ----

    /**
     * The centre always takes focus: the Tip card, or the clock card when there is no Tip.
     * The card is created once and keeps focus; only its content changes (hidden after "не сейчас"). A model never
     * gains or loses its Tip while the page lives.
     */
    private fun renderTip() {
        val tip = model.tip
        if (tip == null) {
            tipBox.addView(noTip(), FrameLayout.LayoutParams(-1, -1))
            return
        }
        val card = tipCard ?: ui.frame().also { card ->
            card.background = ui.rounded(ui.colors.surface1, CARD_RADIUS)
            card.setOnClickListener { activateTip() }
            views[HomeModel.TIP_ID] = card
            // Ring only: scaling a 912 x 416 card would push it into the message slot.
            FocusStyle.apply(ui, card, CARD_RADIUS, scale = false) { has -> if (has) focused(HomeModel.TIP_ID) }
            tipBox.addView(card, FrameLayout.LayoutParams(-1, -1))
            tipCard = card
        }
        card.removeAllViews()
        if (model.tipHidden) {
            card.contentDescription = HIDDEN
            card.addView(
                ui.text(HIDDEN, 40, ui.colors.fg2, Weight.STRONG, lines = 2, lineHeight = 1.15f),
                FrameLayout.LayoutParams(ui.px(848), -2, Gravity.CENTER_VERTICAL).apply { leftMargin = ui.px(32) },
            )
            return
        }
        card.addView(tipText(tip), ui.at(32, 28, 728, Ui.WRAP))
        card.addView(badge(tip.action), ui.at(784, 32, 96, 96))
        val button = Button(ui, tip.actionLabel, R.drawable.ic_play, primary = true)
        tipButton = button
        card.addView(
            button.view,
            FrameLayout.LayoutParams(-2, ui.px(72), Gravity.BOTTOM or Gravity.START).apply {
                leftMargin = ui.px(32)
                bottomMargin = ui.px(32)
            },
        )
        describeTip(tip, tip.actionLabel)
    }

    private fun describeTip(tip: Tip, action: String) {
        tipCard?.contentDescription = listOf(tip.kicker, tip.title, tip.receipt, action).filter { it.isNotEmpty() }.joinToString(", ")
    }

    private fun tipText(tip: Tip): LinearLayout = ui.column().apply {
        addView(ui.text(tip.kicker, 24, ui.colors.fg2))
        addView(
            ui.text(tip.title, 52, weight = Weight.DISPLAY, lines = 2, lineHeight = 1.1f),
            ui.size(Ui.MATCH, Ui.WRAP, top = 8),
        )
        if (tip.receipt.isNotEmpty()) addView(ui.receipt(tip.receipt), ui.size(Ui.WRAP, Ui.WRAP, top = 16))
    }

    private fun badge(action: TipAction): View {
        fun app(pkg: String) = ImageView(ui.context).apply {
            setImageDrawable(appIcon(pkg))
            layoutParams = LinearLayout.LayoutParams(ui.px(64), ui.px(64))
        }
        val content = when (action) {
            is CardAction.Launch -> when (val target = action.action) {
                is LaunchAction.App -> app(target.packageName)
                is LaunchAction.Input -> ui.icon(R.drawable.ic_cable, 56)
                is LaunchAction.Uri -> ui.icon(R.drawable.ic_play, 56)
            }
            is CardAction.HaTile -> ui.icon(R.drawable.ic_lightbulb, 56)
            is TipAction.Resume -> app(action.packageName)
            is TipAction.Open -> action.link.packageName?.let(::app) ?: ui.icon(R.drawable.ic_play, 56)
            TipAction.ChooseApp -> ui.icon(R.drawable.ic_grid, 56)
        }
        return ui.row(Gravity.CENTER).apply {
            background = ui.rounded(ui.colors.surface3, 24)
            addView(content)
        }
    }

    /** The clock card: it holds focus so that BACK has a centre to return to; OK does nothing. */
    private fun noTip(): View = ui.column(Gravity.CENTER).apply {
        clockCard = this
        views[HomeModel.TIP_ID] = this
        FocusStyle.apply(ui, this, CARD_RADIUS, scale = false) { has -> if (has) focused(HomeModel.TIP_ID) }
        bigClock = ui.text("", 80, weight = Weight.DISPLAY, lineHeight = 1.1f).also { addView(it, ui.size(Ui.WRAP, Ui.WRAP)) }
        date = ui.text("", 32, ui.colors.fg2).also { addView(it, ui.size(Ui.WRAP, Ui.WRAP, top = 16)) }
    }

    // ---- actions ----

    private fun activateTip() {
        val tip = model.tip ?: return
        if (model.tipHidden) return
        if (!ConfirmPolicy.required(tip) || confirm(HomeModel.TIP_ID)) activity.runTip(tip)
    }

    private fun activate(item: HomeItem) {
        when (item) {
            is AppItem -> activity.openApp(item.packageName, item.label)
            is EndcapItem -> activity.openEndcap(item.kind)
            is InputItem -> activity.openInput(LaunchAction.Input(item.input))
            is HaTileItem -> if (!ConfirmPolicy.required(item) || confirm(item.id)) activity.haUnavailable()
            is ContentItem -> activity.openContent(item)
            // Info tiles never act (D-A7).
            is InfoItem -> Unit
        }
    }

    /** One OK on an item that needs two: true when this is the second one inside the window. */
    private fun confirm(id: String): Boolean {
        if (armedId != id) disarm()
        val step = armed.press(System.currentTimeMillis())
        armed = step.state
        view.removeCallbacks(disarmLater)
        if (step.fire) {
            show(null)
        } else {
            show(id)
            view.postDelayed(disarmLater, ArmedConfirm.WINDOW_MS)
        }
        return step.fire
    }

    private fun disarm() {
        view.removeCallbacks(disarmLater)
        armed = armed.onFocusLost()
        show(null)
    }

    /** Redraws what was armed and what is armed now. */
    private fun show(id: String?) {
        val before = armedId
        armedId = id
        for (changed in listOfNotNull(before, id).distinct()) {
            if (changed == HomeModel.TIP_ID) {
                val tip = model.tip ?: continue
                val isArmed = id == changed
                val action = if (isArmed) ArmedConfirm.LABEL else tip.actionLabel
                tipButton?.set(action, if (isArmed) R.drawable.ic_alert else R.drawable.ic_play, armed = isArmed)
                describeTip(tip, action)
            } else {
                val index = model.room.indexOfFirst { it.id == changed }
                if (index >= 0) bind(model.room[index], index, model.room.size, Zone.ROOM, false)
            }
        }
    }

    private companion object {
        const val COLUMN_ROWS = 5
        const val ROOM_INFO = "info:room"
        const val CARD_RADIUS = 28
        const val HELD_SCALE = 0.9f
        const val PILL = 999
        const val HIDDEN = "Предложение скрыто до следующего включения"
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("ru"))
    }
}
