package dev.xgimitv.home

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Drawable
import android.media.tv.TvInputManager
import android.os.Bundle
import android.os.FileObserver
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import dev.xgimitv.home.core.config.Config
import dev.xgimitv.home.core.history.UsageHistory
import dev.xgimitv.home.core.home.AppGrid
import dev.xgimitv.home.core.home.AppItem
import dev.xgimitv.home.core.home.Endcap
import dev.xgimitv.home.core.home.GrowingDock
import dev.xgimitv.home.core.home.HomeBuilder
import dev.xgimitv.home.core.home.HomeInputs
import dev.xgimitv.home.core.home.HomeModel
import dev.xgimitv.home.core.home.NavStack
import dev.xgimitv.home.core.home.PendingRequest
import dev.xgimitv.home.core.home.Screen
import dev.xgimitv.home.core.home.ShelfAvailability
import dev.xgimitv.home.core.home.TileState
import dev.xgimitv.home.core.home.TileStatus
import dev.xgimitv.home.core.home.Zone
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.message.CardSlot
import dev.xgimitv.home.core.message.Intake
import dev.xgimitv.home.core.message.Message
import dev.xgimitv.home.core.message.MessageCards
import dev.xgimitv.home.core.message.MessageIntake
import dev.xgimitv.home.core.message.NotificationLog
import dev.xgimitv.home.core.probe.Capabilities
import dev.xgimitv.home.core.probe.QuickAction
import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.status.ChipTarget
import dev.xgimitv.home.core.status.StatusChip
import dev.xgimitv.home.core.status.StatusChips
import dev.xgimitv.home.core.status.StatusInputs
import dev.xgimitv.home.core.theme.CalibrationMode
import dev.xgimitv.home.core.theme.WallSetting
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.Dismissal
import dev.xgimitv.home.core.tip.IntentCard
import dev.xgimitv.home.core.tip.PausedMedia
import dev.xgimitv.home.core.tip.Tip
import dev.xgimitv.home.core.tip.TipAction
import dev.xgimitv.home.core.tip.TipContext
import dev.xgimitv.home.core.tip.TipRouter
import dev.xgimitv.home.data.InstalledApp
import dev.xgimitv.home.data.PushedFiles
import dev.xgimitv.home.ui.AboutDataPage
import dev.xgimitv.home.ui.AppsPage
import dev.xgimitv.home.ui.CalibrationPage
import dev.xgimitv.home.ui.HomePage
import dev.xgimitv.home.ui.HowToPage
import dev.xgimitv.home.ui.LogPage
import dev.xgimitv.home.ui.MessageCardView
import dev.xgimitv.home.ui.Page
import dev.xgimitv.home.ui.SettingsPage
import dev.xgimitv.home.ui.Ui
import java.time.ZoneId

/**
 * The whole launcher: one activity that gathers local facts at a settle (screen on, return from an app), hands them to
 * `:core` and draws what comes back. Sub-screens are pages above Home; BACK never leaves the launcher.
 */
class MainActivity : Activity() {
    val app: HaloApp get() = application as HaloApp

    /** What one settle saw. Home is built from it and not rebuilt while it stays on screen. */
    private class Settle(
        val atMs: Long,
        val justClosed: String?,
        val config: Config,
        val cards: List<IntentCard>,
        val apps: Map<String, InstalledApp>,
        val caps: Capabilities,
        /** Installed apps by package, with the owner's renames. */
        val labels: Map<String, String>,
        val paused: List<PausedMedia>,
    )

    private lateinit var settled: Settle
    private lateinit var model: HomeModel
    private var nav = NavStack.EMPTY
    private var page: Page? = null
    private lateinit var ui: Ui
    private lateinit var root: FrameLayout
    private lateinit var pageLayer: FrameLayout
    private lateinit var cardLayer: FrameLayout
    private var slot = CardSlot()

    private var started = false
    private var needsSettle = true
    private var settledAtMs = 0L
    private var screenOffAtMs = 0L

    /** The app Home started last; it is not proposed right after it is left. */
    private var launched: String? = null

    /** Android Settings was opened from Настройки: coming back returns there, not to Home. */
    private var inSystemSettings = false

    /** A setting changed what Home holds, so it is rebuilt the next time it is drawn. */
    private var modelStale = false

    /** Posted afresh for every card shown, so it always ends the newest one. */
    private val expireCard = Runnable {
        slot = slot.copy(card = null)
        MessageCardView.hide(ui, cardLayer)
    }

    private val screenState = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                screenOffAtMs = System.currentTimeMillis()
            } else if (started && settledAtMs < screenOffAtMs) {
                // The screen came back without the activity having been stopped; otherwise onStart settles.
                settle(justClosed = null)
            }
        }
    }

    private val timeTick = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            (page as? HomePage)?.tick()
        }
    }

    private var cardsWatch: FileObserver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pageLayer = FrameLayout(this).apply { clipChildren = false }
        cardLayer = FrameLayout(this).apply { clipChildren = false }
        root = FrameLayout(this).apply {
            clipChildren = false
            addView(pageLayer, FrameLayout.LayoutParams(-1, -1))
            addView(cardLayer)
        }
        setContentView(root)
        registerReceiver(
            screenState,
            IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) },
        )
        cardsWatch = watchCards()
    }

    override fun onStart() {
        super.onStart()
        started = true
        registerReceiver(timeTick, IntentFilter(Intent.ACTION_TIME_TICK).apply { addAction(Intent.ACTION_TIMEZONE_CHANGED) })
        app.inputs.onChange = { (page as? HomePage)?.updateInputs() }
        if (!needsSettle) return
        needsSettle = false
        val justClosed = launched
        launched = null
        settle(justClosed)
    }

    override fun onStop() {
        super.onStop()
        started = false
        needsSettle = true
        unregisterReceiver(timeTick)
        app.inputs.onChange = null
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(screenState)
        cardsWatch?.stopWatching()
    }

    /** HOME while the launcher is in front: back to Home with focus on the Tip, nothing re-ranked. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!intent.hasCategory(Intent.CATEGORY_HOME)) return
        inSystemSettings = false
        // When the launcher was behind another app, the settle in onStart goes to Home.
        if (needsSettle || !app.store.firstRunDone) return
        nav = NavStack.EMPTY
        render(null)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        @Suppress("DEPRECATION") // the insets controller replacement starts at API 30; minSdk is 28
        if (hasFocus) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val dpad = event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT
        val current = page
        if (dpad && current != null) {
            // The page sees the press; the release of a handled press is swallowed with it.
            if (event.action == KeyEvent.ACTION_DOWN && current.onKey(event.keyCode)) {
                handledKey = event.keyCode
                return true
            }
            if (event.action == KeyEvent.ACTION_UP && handledKey == event.keyCode) {
                handledKey = 0
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private var handledKey = 0

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (page?.onBack() == true) return
        back()
    }

    // ---- settle ----

    /** Gathers the facts, rebuilds Home and, unless the user only stepped into Android Settings, returns to it. */
    private fun settle(justClosed: String?) {
        val now = System.currentTimeMillis()
        settledAtMs = now
        val store = app.store
        val apps = app.catalog.load()
        val config = app.files.config()
        val labels = apps.mapValues { (pkg, installed) -> config.renames[pkg] ?: installed.label }
        settled = Settle(now, justClosed, config, app.files.cards(), apps, app.device.probe(), labels, app.media.paused())
        store.events.let { events -> UsageHistory.prune(events, now).let { if (it.size != events.size) store.events = it } }
        store.dismissals.let { all ->
            val live = all.filter { now - it.atMs < TipRouter.DISMISS_WINDOW_MS }
            if (live.size != all.size) store.dismissals = live
        }
        // Whatever arrived while Home was not looking goes to the log, before the chip counts it (D-A12).
        intakeCards(settled.cards, homeVisible = false)
        model = buildHome()
        modelStale = false
        if (inSystemSettings) {
            inSystemSettings = false
            render("system")
        } else {
            nav = if (store.firstRunDone) NavStack.EMPTY else NavStack.EMPTY.push(Screen.CALIBRATION, null)
            render(null)
        }
    }

    private fun buildHome(): HomeModel {
        val store = app.store
        return HomeBuilder.build(
            HomeInputs(
                config = settled.config,
                installed = settled.labels,
                grownDock = store.grownDock,
                roomInputs = roomInputs(),
                shelf = ShelfAvailability(),
                ctx = TipContext(
                    nowMs = settled.atMs,
                    zone = ZoneId.systemDefault(),
                    suggestionsEnabled = store.suggestions,
                    events = store.events,
                    inputWake = app.inputs.lastWake,
                    dismissals = store.dismissals,
                    justClosed = settled.justClosed,
                    cards = settled.cards,
                    paused = settled.paused,
                ),
                status = statusInputs(),
            ),
        )
    }

    /** The inputs the framework lists; a vendor HDMI player with no listed HDMI input still gets one HDMI tile. */
    private fun roomInputs(): List<String> {
        val ports = app.inputs.ports().map { it.name }
        val vendorOnly = QuickAction.HDMI in settled.caps.quickActions && ports.none { it.startsWith("hdmi") }
        return if (vendorOnly) listOf("hdmi1") + ports else ports
    }

    private fun statusInputs() = StatusInputs(
        wallCalibrated = app.store.wall.calibrated,
        logCount = app.store.log.count,
    )

    private fun inputStatus(name: String): TileStatus? {
        val port = app.inputs.ports().firstOrNull { it.name == name } ?: return null
        return when (app.inputs.state(port)) {
            TvInputManager.INPUT_STATE_CONNECTED -> TileStatus(TileState.ON, "есть сигнал")
            TvInputManager.INPUT_STATE_CONNECTED_STANDBY -> TileStatus(TileState.OFF, "в режиме ожидания")
            TvInputManager.INPUT_STATE_DISCONNECTED -> TileStatus(TileState.OFF, "нет сигнала")
            else -> null
        }
    }

    // ---- pages ----

    fun show(screen: Screen, originId: String?) {
        nav = nav.push(screen, originId)
        render(null)
    }

    private fun back() {
        val pop = nav.pop() ?: return
        nav = pop.stack
        render(pop.restoreId)
    }

    private fun newUi(floor: Int = app.store.wall.floor): Ui = Ui(this, app.fonts, app.store.theme, floor)

    private fun render(restoreId: String?) {
        ui = newUi()
        root.setBackgroundColor(ui.colors.wall)
        val next = createPage(nav.top)
        page = next
        pageLayer.removeAllViews()
        pageLayer.addView(next.view)
        redrawCard(entering = false)
        next.focus(restoreId)
    }

    private fun createPage(screen: Screen?): Page {
        val store = app.store
        return when (screen) {
            null -> homePage()
            Screen.LOG -> LogPage(this, ui, store.log)
            Screen.APPS -> AppsPage(
                this,
                ui,
                AppGrid.order(
                    installed = settled.labels,
                    hidden = settled.config.hidden,
                    exclude = setOf(packageName),
                    events = store.events,
                    nowMs = settled.atMs,
                    order = store.appOrder,
                ),
                store.appOrder,
                settled.atMs,
                settled.config.columns,
                ::appIcon,
            )
            Screen.SETTINGS -> SettingsPage(this, ui, about())
            Screen.SETTINGS_ABOUT_DATA -> AboutDataPage(ui)
            Screen.CALIBRATION -> CalibrationPage(
                this,
                if (store.firstRunDone) CalibrationMode.RECALIBRATE else CalibrationMode.FIRST_RUN,
                store.wall,
                ::newUi,
            )
            Screen.HOW_TO -> HowToPage(this, ui, firstRun = !store.firstRunDone)
            // Home Assistant and the shelf are separate features; nothing pushes these screens yet.
            Screen.SETTINGS_HA, Screen.SHELF, Screen.MOVIE, Screen.CHANNELS -> error("$screen is not built")
        }
    }

    private fun homePage(): HomePage {
        if (modelStale) {
            modelStale = false
            val rebuilt = buildHome()
            // "не сейчас" holds until the next settle: a rebuild must not bring up the next proposal.
            model = if (model.tipHidden && rebuilt.tip != null) rebuilt.copy(tip = model.tip, tipHidden = true) else rebuilt
        }
        model = model.copy(strip = StatusChips.build(statusInputs(), System.currentTimeMillis()).chips)
        val dockRemoval = if (settled.config.dock.isEmpty()) ::removeFromDock else null
        return HomePage(this, ui, model, ::appIcon, ::inputStatus, dockRemoval)
    }

    private fun about(): String {
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        val hdmi = if (QuickAction.HDMI in settled.caps.quickActions) " · HDMI есть" else ""
        return "версия $version · профиль ${app.device.profile.id}$hdmi"
    }

    private fun appIcon(pkg: String): Drawable? = settled.apps[pkg]?.let(app.catalog::icon)

    // ---- Home actions ----

    /** BACK on the Tip is evidence: the same proposal is skipped for a day (D-A5). */
    fun dismissTip(tip: Tip) {
        app.store.dismissals = app.store.dismissals + Dismissal(tip.key, System.currentTimeMillis())
        model = model.copy(tipHidden = true)
    }

    fun openChip(chip: StatusChip, id: String) {
        when (chip.target) {
            ChipTarget.LOG -> show(Screen.LOG, id)
            ChipTarget.CALIBRATION -> show(Screen.CALIBRATION, id)
            // The HA status page arrives with the Home Assistant feature; its chips cannot appear before it.
            ChipTarget.HA_STATUS, ChipTarget.NONE -> Unit
        }
    }

    fun openEndcap(kind: Endcap, id: String) {
        show(if (kind == Endcap.APPS) Screen.APPS else Screen.SETTINGS, id)
    }

    fun openApp(pkg: String, label: String) {
        val installed = settled.apps[pkg]
        if (installed == null || !app.opener.app(installed)) {
            failed("Не удалось открыть $label")
            return
        }
        launched = pkg
        val store = app.store
        if (settled.config.dock.isEmpty()) {
            store.grownDock = GrowingDock.add(store.grownDock, pkg, settled.apps.keys - settled.config.hidden)
        }
        val now = System.currentTimeMillis()
        store.events = UsageHistory.record(store.events, LaunchEvent(pkg, now), store.suggestions, now)
    }

    /** Hold OK on a grown dock tile: its place falls free and focus goes to the next item along the dock. */
    private fun removeFromDock(item: AppItem) {
        val store = app.store
        val index = model.ids(Zone.DOCK).indexOf(item.id)
        store.grownDock = GrowingDock.remove(store.grownDock, item.packageName)
        model = HomeBuilder.withDock(model, settled.config, settled.labels, store.grownDock)
        render(model.ids(Zone.DOCK)[index])
        post(Message(APP_SOURCE, "Убрано из дока: ${item.label}"), showNow = true)
    }

    fun openInput(input: LaunchAction.Input) {
        if (!app.opener.input(input, settled.caps)) failed("Не удалось открыть ${input.label}")
    }

    fun runTip(tip: Tip) {
        when (val action = tip.action) {
            is CardAction.Launch -> when (val target = action.action) {
                is LaunchAction.App -> openApp(target.packageName, settled.labels[target.packageName] ?: tip.title)
                is LaunchAction.Input -> openInput(target)
                is LaunchAction.Uri -> if (!app.opener.uri(target.uri)) failed("Не удалось открыть «${tip.title}»")
            }
            is CardAction.HaTile -> haUnavailable()
            is TipAction.Resume -> {
                app.media.play(action.packageName)
                openApp(action.packageName, settled.labels[action.packageName] ?: tip.title)
            }
            TipAction.ChooseApp -> show(Screen.APPS, HomeModel.TIP_ID)
        }
    }

    /** Nothing can reach Home Assistant yet, so a room action says it was not sent and changes nothing (UX-R7). */
    fun haUnavailable() = failed(PendingRequest.FAILURE_MESSAGE)

    // ---- settings ----

    fun settingsChanged(rowId: String) {
        modelStale = true
        render(rowId)
    }

    fun forgetHistory() {
        app.store.events = emptyList()
        app.store.dismissals = emptyList()
        modelStale = true
    }

    fun openSystemSettings() {
        if (app.opener.start(Intent(Settings.ACTION_SETTINGS))) {
            inSystemSettings = true
        } else {
            failed("Не удалось открыть настройки Android")
        }
    }

    fun finishCalibration(setting: WallSetting) {
        app.store.wall = setting
        modelStale = true
        if (app.store.firstRunDone) {
            back()
        } else {
            nav = NavStack.EMPTY.push(Screen.HOW_TO, null)
            render(null)
        }
    }

    /** BACK on S5: the first run skips to Home uncalibrated, a recalibration keeps the old value. */
    fun leaveCalibration(setting: WallSetting) {
        app.store.wall = setting
        if (app.store.firstRunDone) back() else endFirstRun()
    }

    fun leaveHowTo() {
        if (app.store.firstRunDone) back() else endFirstRun()
    }

    private fun endFirstRun() {
        app.store.firstRunDone = true
        modelStale = true
        nav = NavStack.EMPTY
        render(null)
    }

    // ---- messages ----

    fun clearLog() {
        app.store.log = NotificationLog()
        render(null)
    }

    /** A failure of something the user just did: shown where they are, and logged. */
    private fun failed(text: String) = post(Message(APP_SOURCE, text), showNow = true)

    private fun post(message: Message, showNow: Boolean) {
        val now = System.currentTimeMillis()
        val before = CardSlot(slot.card, app.store.log)
        slot = if (showNow) before.show(message, now, ZoneId.systemDefault()) else before.logOnly(message, now)
        app.store.log = slot.log
        if (showNow) {
            redrawCard(entering = true)
            cardLayer.removeCallbacks(expireCard)
            cardLayer.postDelayed(expireCard, MessageCards.LIFETIME_MS)
        }
        (page as? HomePage)?.refreshStrip(StatusChips.build(statusInputs(), now).chips)
    }

    private fun redrawCard(entering: Boolean) {
        val card = slot.card
        if (card == null || System.currentTimeMillis() - card.shownAtMs >= MessageCards.LIFETIME_MS) {
            cardLayer.removeAllViews()
            return
        }
        // The card layer is the same 1920 x 1080 design frame the pages use.
        cardLayer.layoutParams = FrameLayout.LayoutParams(ui.px(1920), ui.px(1080), Gravity.CENTER)
        MessageCardView.show(ui, cardLayer, card, onHome = nav.top == null, entering = entering)
    }

    /**
     * `now` cards that are new: drawn while Home is in view, otherwise logged (D-A12). Cards without `now` wait for
     * the next settle and reach the screen only as a Tip. No tiles are configured yet, so `ha:` cards are unknown.
     */
    private fun intakeCards(cards: List<IntentCard>, homeVisible: Boolean) {
        val store = app.store
        val seen = store.seenCards
        val handled = HashSet<String>()
        for (card in cards) {
            if (!card.now || card.id in seen || card.action is CardAction.HaTile) continue
            val intake = MessageIntake.forCard(card, homeVisible, System.currentTimeMillis())
            if (intake != Intake.ShowCard && intake != Intake.LogOnly) continue
            post(Message(CARD_SOURCE, "${card.title} · ${card.reason}"), showNow = intake == Intake.ShowCard)
            handled += card.id
        }
        val ids = cards.mapTo(HashSet()) { it.id }
        val next = seen.filterTo(HashSet()) { it in ids }.apply { addAll(handled) }
        if (next != seen) store.seenCards = next
    }

    /** adb writes `cards.json` in place; a `now` card in it is shown while Home is in view. */
    @Suppress("DEPRECATION") // the File constructor starts at API 29; minSdk is 28
    private fun watchCards(): FileObserver? {
        val directory = app.files.directory ?: return null
        val observer = object : FileObserver(directory.path, CLOSE_WRITE or MOVED_TO) {
            override fun onEvent(event: Int, path: String?) {
                if (path != PushedFiles.CARDS) return
                runOnUiThread { intakeCards(app.files.cards(), homeVisible = started && nav.top == null) }
            }
        }
        observer.startWatching()
        return observer
    }

    companion object {
        /** Who a message is from when it is the launcher itself, and a pushed card. */
        const val APP_SOURCE = "Halo TV"
        const val CARD_SOURCE = "Подсказка"
    }
}
