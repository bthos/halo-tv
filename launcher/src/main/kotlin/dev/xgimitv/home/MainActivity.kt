package dev.xgimitv.home

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.tv.TvInputManager
import android.os.Bundle
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast
import dev.xgimitv.home.core.config.Config
import dev.xgimitv.home.core.history.UsageHistory
import dev.xgimitv.home.core.home.AppGrid
import dev.xgimitv.home.core.home.AppItem
import dev.xgimitv.home.core.home.ContentItem
import dev.xgimitv.home.core.home.ContentKind
import dev.xgimitv.home.core.home.Endcap
import dev.xgimitv.home.core.home.GrowingDock
import dev.xgimitv.home.core.home.HomeBuilder
import dev.xgimitv.home.core.home.HomeInputs
import dev.xgimitv.home.core.ha.HaCall
import dev.xgimitv.home.core.ha.HaCommands
import dev.xgimitv.home.core.ha.HaTiles
import dev.xgimitv.home.core.home.HaTileItem
import dev.xgimitv.home.core.home.HomeModel
import dev.xgimitv.home.core.home.NavStack
import dev.xgimitv.home.core.home.Position
import dev.xgimitv.home.core.home.PositionCodec
import dev.xgimitv.home.core.home.ReturnRules
import dev.xgimitv.home.core.home.Screen
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.home.keepOrder
import dev.xgimitv.home.core.home.TileState
import dev.xgimitv.home.core.home.TileStatus
import dev.xgimitv.home.core.home.Zone
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.launch.OpenOnStart
import dev.xgimitv.home.core.message.CardSlot
import dev.xgimitv.home.core.message.Intake
import dev.xgimitv.home.core.message.Message
import dev.xgimitv.home.core.message.MessageCards
import dev.xgimitv.home.core.message.MessageIntake
import dev.xgimitv.home.core.message.NotificationLog
import dev.xgimitv.home.core.playlist.Channel
import dev.xgimitv.home.core.playlist.StreamLink
import dev.xgimitv.home.core.probe.Capabilities
import dev.xgimitv.home.core.probe.QuickAction
import dev.xgimitv.home.core.system.AccessId
import dev.xgimitv.home.core.system.AccessRow
import dev.xgimitv.home.core.system.SystemScreen
import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.rtve.LiveChannel
import dev.xgimitv.home.core.rtve.RtveLinks
import dev.xgimitv.home.core.setup.SetupMode
import dev.xgimitv.home.core.shelf.ChannelHistory
import dev.xgimitv.home.core.shelf.ChannelLaunch
import dev.xgimitv.home.core.shelf.ContinueList
import dev.xgimitv.home.core.shelf.FeedKind
import dev.xgimitv.home.core.shelf.SearchState
import dev.xgimitv.home.core.shelf.ShelfKind
import dev.xgimitv.home.core.shelf.ShelfLink
import dev.xgimitv.home.core.shelf.ShelfLinks
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.Situation
import dev.xgimitv.home.core.shelf.Watchlist
import dev.xgimitv.home.core.shelf.WatchProvider
import dev.xgimitv.home.core.status.ChipTarget
import dev.xgimitv.home.core.status.StatusChip
import dev.xgimitv.home.core.status.StatusChips
import dev.xgimitv.home.core.status.StatusInputs
import dev.xgimitv.home.core.theme.CalibrationMode
import dev.xgimitv.home.core.theme.WallSetting
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.Dismissal
import dev.xgimitv.home.core.tip.IntentCard
import dev.xgimitv.home.core.tip.Leaving
import dev.xgimitv.home.core.tip.PausedMedia
import dev.xgimitv.home.core.tip.Tip
import dev.xgimitv.home.core.tip.TipAction
import dev.xgimitv.home.core.tip.TipRouter
import dev.xgimitv.home.data.InstalledApp
import dev.xgimitv.home.data.PushedFiles
import dev.xgimitv.home.core.screensaver.DayPart
import dev.xgimitv.home.core.screensaver.SaverHost
import dev.xgimitv.home.core.window.WindowOwn
import dev.xgimitv.home.core.window.WindowView
import dev.xgimitv.home.core.window.WindowViews
import dev.xgimitv.home.data.cards
import dev.xgimitv.home.data.tipContext
import dev.xgimitv.home.saver.ScreensaverActivity
import dev.xgimitv.home.ui.SaverPage
import dev.xgimitv.home.ui.AccessPage
import dev.xgimitv.home.ui.AboutDataPage
import dev.xgimitv.home.ui.AppsPage
import dev.xgimitv.home.ui.CalibrationPage
import dev.xgimitv.home.ui.CardPage
import dev.xgimitv.home.ui.HaPage
import dev.xgimitv.home.ui.HaSetupPage
import dev.xgimitv.home.ui.ChannelsPage
import dev.xgimitv.home.ui.HomePage
import dev.xgimitv.home.ui.HowToPage
import dev.xgimitv.home.ui.LogPage
import dev.xgimitv.home.ui.MessageCardView
import dev.xgimitv.home.ui.Page
import dev.xgimitv.home.ui.RtvePage
import dev.xgimitv.home.ui.SettingsPage
import dev.xgimitv.home.ui.SetupPage
import dev.xgimitv.home.ui.ShelfPage
import dev.xgimitv.home.ui.SourcesPage
import dev.xgimitv.home.ui.Ui
import dev.xgimitv.home.ui.WindowPage
import dev.xgimitv.home.ui.afterFirstFrame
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
        val justClosedKey: String?,
        val config: Config,
        var cards: List<IntentCard>,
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

    /** The channel (`channel:<idAsset>`) or title (`title:<key>`) started last; not proposed right after it is left. */
    private var launchedKey: String? = null

    // What the shelf pages above Home are showing.
    private var shelfKind = ShelfKind.CONTINUE
    private var cardTitle: ShelfTitle? = null
    private var setupMode = SetupMode.KEY

    /** The submitted RTVE search, kept while the RTVE screen or a card above it is open. */
    var search: SearchState? = null

    /** A screen above Home may have changed the lists or feeds its shelf tiles speak of. */
    private var contentStale = false

    /** A restored search whose request has not been asked again yet. */
    private var searchCut = false

    private var resumed = false

    /** This is the first Halo TV of the boot: `open_on_start` is launched once Home has been drawn. */
    private var startPending = false
    private val openOnStart = Runnable { launchOnStart() }
    private var firstFrameDrawn = false
    private var dreaming = false
    private val ticker = Handler(Looper.getMainLooper())
    private val refreshTick = object : Runnable {
        override fun run() {
            firstFrameDrawn = true
            app.shelf.refreshDue(situation())
            app.shelf.syncBackdrops()
            ticker.postDelayed(this, REFRESH_TICK_MS)
        }
    }

    /** The position read at start, until the first settle applies it. */
    private var restored: Position? = null

    /** When the window last took focus: HOME goes Home only if it has had it for a while. */
    private var focusedAtMs = 0L

    /** Home or a screen above it is what the user sees. */
    val inView: Boolean get() = started && !dreaming

    /** The Home-only screensaver (AC-4): starts after the remote has been idle on Home. */
    private val startScreensaver = Runnable { startActivity(ScreensaverActivity.intent(this, preview = false)) }

    /** The access whose system screen is open, so focus can move on once it is granted. */
    private var accessOpened: AccessId? = null

    /** The role dialog that is open: the row it was asked from, and when. */
    private var roleAsked: Pair<AccessRow, Long>? = null

    /** The row whose role dialog was never shown: its other screen is opened by the resume that follows. */
    private var roleRefused: AccessRow? = null

    /** A setting changed what Home holds, so it is rebuilt the next time it is drawn. */
    private var modelStale = false

    /** Posted afresh for every card shown, so it always ends the newest one. */
    private val expireCard = Runnable {
        slot = slot.copy(card = null)
        MessageCardView.hide(ui, cardLayer)
    }

    private val screenState = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOffAtMs = System.currentTimeMillis()
                    leaveSetup()
                }
                Intent.ACTION_DREAMING_STARTED -> {
                    dreaming = true
                    // The setup server never runs under the screensaver (AC-24).
                    leaveSetup()
                }
                Intent.ACTION_DREAMING_STOPPED -> dreaming = false
                // The screen came back without the activity having been stopped; otherwise onStart settles.
                Intent.ACTION_SCREEN_ON -> if (started && settledAtMs < screenOffAtMs) settle(justClosed = null)
            }
        }
    }

    private val timeTick = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            page?.tick()
        }
    }

    private var cardsWatch: FileObserver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app.home = this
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
            IntentFilter(Intent.ACTION_SCREEN_ON).apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_DREAMING_STARTED)
                addAction(Intent.ACTION_DREAMING_STOPPED)
            },
        )
        cardsWatch = watchCards()
        app.shelf.onChange = ::shelfChanged
        app.ha.onChange = ::haChanged
        app.ha.onTiles = ::tilesChanged
        app.ha.onMessage = ::haMessage
        // Read and removed at once: whatever goes wrong with it, the next start is on Home (AC-8).
        restored = PositionCodec.decode(app.store.takePosition(), app.boot, app.build)
        launched = restored?.closed
        launchedKey = restored?.closedKey
        restored?.closed?.let(app.ha::wasOpened)
        if (OpenOnStart.due(app.boot, app.store.startBoot, SystemClock.elapsedRealtime())) {
            startPending = true
            app.store.startBoot = app.boot
        }
    }

    override fun onStart() {
        super.onStart()
        started = true
        registerReceiver(timeTick, IntentFilter(Intent.ACTION_TIME_TICK).apply { addAction(Intent.ACTION_TIMEZONE_CHANGED) })
        app.inputs.onChange = { (page as? HomePage)?.updateInputs() }
        // Before the settle, so a network that appears while Home is being drawn still counts as new (AC-7).
        app.network.watch(::networkBack)
        if (!needsSettle) return
        needsSettle = false
        val justClosed = launched
        launched = null
        settle(justClosed)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        dreaming = false
        app.ha.front()
        // The user is back: a resume still waiting for its app must not act later (AC-6).
        app.media.cancelResume()
        // A wake that did not stop the activity has no settle to see the card (AC-23).
        if (wokeOnCard()) {
            nav = NavStack.EMPTY
            render(null)
        }
        // Some system screens only cover the launcher, so this is where the state is read again (AC-3).
        (page as? AccessPage)?.refresh(accessOpened)
        (page as? SaverPage)?.bind()
        (page as? HaPage)?.bind()
        (page as? WindowPage)?.opened = false
        accessOpened = null
        // Only now: opening it in onActivityResult would have this resume take its flags back.
        roleRefused?.let {
            roleRefused = null
            openWithoutRole(it)
        }
        // After the first frame: a refresh never happens before it (AC-1).
        ticker.postDelayed(refreshTick, FIRST_REFRESH_MS)
        if (startPending) {
            startPending = false
            // Home is drawn first (AC-15).
            ticker.postDelayed(openOnStart, FIRST_REFRESH_MS)
        }
        armScreensaver()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        // No armed tile survives leaving Home.
        (page as? HomePage)?.disarm()
        // Whatever covers the launcher may take the process with it (AC-6).
        save()
        ticker.removeCallbacks(refreshTick)
        ticker.removeCallbacks(startScreensaver)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        app.saver.ranOut = false
        // Whoever already uses the remote is not taken elsewhere.
        ticker.removeCallbacks(openOnStart)
        armScreensaver()
    }

    /** Counts the idle time again. It runs only while Home itself is in front and the system does not do it. */
    private fun armScreensaver() {
        ticker.removeCallbacks(startScreensaver)
        if (!resumed || app.saver.ranOut) return
        val delay = SaverHost.homeTimerMs(app.saver.facts(settled.config), homeInFront = nav.top == null) ?: return
        ticker.postDelayed(startScreensaver, delay)
    }

    override fun onStop() {
        super.onStop()
        // Screen off is its own report; only something else on the screen covers Home.
        if (getSystemService(PowerManager::class.java).isInteractive) app.ha.covered()
        started = false
        needsSettle = true
        ticker.removeCallbacks(openOnStart)
        unregisterReceiver(timeTick)
        app.inputs.onChange = null
        app.network.unwatch()
        app.posters.cancel()
        leaveSetup()
        save()
    }

    private fun save() {
        val current = page ?: return
        val position = Position.capture(
            boot = app.boot,
            build = app.build,
            nav = nav,
            top = current.spot(),
            shelf = shelfKind.takeIf { nav.frames.any { it.screen == Screen.SHELF } },
            card = cardTitle?.key?.takeIf { nav.frames.any { it.screen == Screen.MOVIE } },
            search = search,
            closed = launched,
            closedKey = launchedKey,
            accessOpened = accessOpened,
        )
        app.store.savePosition(PositionCodec.encode(position))
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(screenState)
        cardsWatch?.stopWatching()
        page?.dispose()
        app.shelf.onChange = null
        app.ha.onChange = null
        app.ha.onTiles = null
        app.ha.onMessage = null
        if (app.home === this) app.home = null
    }

    /** HOME while the launcher is in front: back to Home with focus on the Tip. HOME from elsewhere is a return. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!intent.hasCategory(Intent.CATEGORY_HOME)) return
        if (!app.store.firstRunDone) return
        if (!ReturnRules.homeGoesHome(hasWindowFocus(), SystemClock.elapsedRealtime() - focusedAtMs)) return
        nav = NavStack.EMPTY
        render(null)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        @Suppress("DEPRECATION") // the insets controller replacement starts at API 30; minSdk is 28
        if (hasFocus) {
            focusedAtMs = SystemClock.elapsedRealtime()
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) page?.keyPressed()
        val dpad = event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT
        val current = page
        if (dpad && current != null) {
            // The page sees the press; the release of a handled press is swallowed with it.
            if (event.action == KeyEvent.ACTION_DOWN && current.onKey(event.keyCode)) {
                // The framework does not see this press, and the idle count must.
                onUserInteraction()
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

    /** Gathers the facts, rebuilds Home and puts the screen the user left back as it was. */
    private fun settle(justClosed: String?) {
        val now = System.currentTimeMillis()
        settledAtMs = now
        // Before anything changes: where the page that was left stands.
        var top = page?.spot()
        val store = app.store
        val apps = app.catalog.load()
        val config = app.files.config()
        val labels = apps.mapValues { (pkg, installed) -> config.renames[pkg] ?: installed.label }
        val justClosedKey = launchedKey
        launchedKey = null
        app.shelf.pushed = config.shelf
        app.shelf.purge(now)
        settled = Settle(now, justClosed, justClosedKey, config, app.cards(), apps, app.device.probe(), labels, app.media.paused())
        store.events.let { events -> UsageHistory.prune(events, now).let { if (it.size != events.size) store.events = it } }
        store.dismissals.let { all ->
            val live = all.filter { now - it.atMs < TipRouter.DISMISS_WINDOW_MS }
            if (live.size != all.size) store.dismissals = live
        }
        // Whatever arrived while Home was not looking goes to the log, before the chip counts it (D-A12).
        intakeCards(settled.cards, homeVisible = false)
        model = buildHome()
        modelStale = false
        restored?.let { saved ->
            restored = null
            val title = saved.card?.let { findTitle(it, saved.search) }
            title?.let { cardTitle = it }
            val position = if (saved.card == null) saved else saved.withCard(title)
            nav = position.nav
            top = position.top
            position.shelf?.let { shelfKind = it }
            search = position.search
            accessOpened = position.accessOpened
            // The request that was running went with the process; it stays «loading» until it is asked again.
            searchCut = search?.loading == true
        }
        if (wokeOnCard()) {
            nav = NavStack.EMPTY
            top = null
        }
        // A first run goes on from the step it was on.
        if (!store.firstRunDone && nav.frames.isEmpty()) {
            nav = NavStack.EMPTY.push(Screen.CALIBRATION, Spot())
            top = null
        }
        // Home under a restored sub-screen is rebuilt when it is next shown.
        contentStale = nav.frames.isNotEmpty()
        app.posters.hold()
        render(top)
        pageLayer.afterFirstFrame { afterSettle() }
    }

    /** What the first frame does without: poster downloads and the refreshes opening these screens would run. */
    private fun afterSettle() {
        app.posters.release()
        if (!started) return
        firstFrameDrawn = true
        if (searchCut) {
            searchCut = false
            search?.let {
                it.loading = false
                searchMore()
            }
        }
        when (nav.top) {
            Screen.RTVE -> {
                refreshShelf(FeedKind.NOW_NEXT)
                refreshShelf(FeedKind.CATALOGUE)
            }
            Screen.CHANNELS -> refreshShelf(FeedKind.PLAYLIST)
            Screen.SHELF -> if (shelfKind == ShelfKind.TRENDS) refreshShelf(FeedKind.TMDB)
            Screen.WINDOW -> refreshWindowList()
            else -> Unit
        }
    }

    /** True once, for the return that a wake with a card on the wall causes. */
    private fun wokeOnCard(): Boolean {
        val at = app.saver.cardWakeAtMs
        app.saver.cardWakeAtMs = null
        return ReturnRules.wakeLandsHome(at, SystemClock.elapsedRealtime())
    }

    /** The card's title from what is stored here; an entry purged of its name does not count. */
    private fun findTitle(key: String, search: SearchState?): ShelfTitle? {
        val shelf = app.shelf
        val saved = sequence {
            yieldAll(shelf.store.continued.map { it.title })
            yieldAll(shelf.store.watchlist.map { it.title })
            yieldAll(search?.titles.orEmpty())
            yieldAll(shelf.trends().flatMap { it.titles })
            yieldAll(shelf.catalogue().flatMap { it.titles })
        }
        return saved.firstOrNull { it.key == key && it.name.isNotEmpty() }
    }

    private fun buildHome(): HomeModel {
        val store = app.store
        // A redraw can come long after the settle: a card may have begun or ended since.
        val now = System.currentTimeMillis()
        return HomeBuilder.build(
            HomeInputs(
                config = settled.config,
                installed = settled.labels,
                grownDock = store.grownDock,
                roomInputs = roomInputs(),
                haTiles = app.ha.tileSpecs(now),
                shelf = app.shelf.availability(),
                ctx = app.tipContext(now, settled.cards, settled.paused, settled.justClosed, settled.justClosedKey),
                status = statusInputs(),
                windowViews = windowCount(),
            ),
        )
    }

    /** The views the «Окно» tile speaks of: what is not hidden, own ones included. */
    private fun windowCount(): Int {
        val hidden = app.store.windowHidden
        return app.windowList.latest.count { it.key !in hidden } + app.store.windowOwn.size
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
        haLink = app.haStore.state,
        haOfflineSinceMs = app.haStore.offlineSinceMs,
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

    fun show(screen: Screen) {
        contentStale = true
        nav = nav.push(screen, page?.spot() ?: Spot())
        render(null)
    }

    private fun back() {
        val pop = nav.pop() ?: return
        nav = pop.stack
        render(pop.below)
    }

    private fun newUi(floor: Int = app.store.wall.floor): Ui = Ui(this, app.fonts, app.store.theme, floor)

    private fun render(spot: Spot?) {
        ui = newUi()
        // On the window, not on the root view: the wall is then filled once per frame, not twice.
        window.setBackgroundDrawable(ColorDrawable(ui.colors.wall))
        page?.dispose()
        app.posters.cancel()
        if (nav.frames.none { it.screen == Screen.RTVE }) search = null
        val next = createPage(nav.top, spot)
        page = next
        pageLayer.removeAllViews()
        pageLayer.addView(next.view)
        redrawCard(entering = false)
        next.focus(spot)
        armScreensaver()
    }

    private fun createPage(screen: Screen?, spot: Spot?): Page {
        val store = app.store
        return when (screen) {
            null -> homePage()
            Screen.LOG -> LogPage(this, ui, store.log)
            Screen.APPS -> AppsPage(
                this,
                ui,
                keepOrder(
                    AppGrid.order(
                        installed = settled.labels,
                        hidden = settled.config.hidden,
                        exclude = setOf(packageName),
                        events = store.events,
                        nowMs = settled.atMs,
                        order = store.appOrder,
                    ),
                    spot?.order,
                ) { it.id },
                store.appOrder,
                spot?.orderedAtMs ?: settled.atMs,
                settled.config.columns,
                ::appIcon,
            )
            Screen.SETTINGS -> SettingsPage(this, ui, about())
            Screen.ACCESS -> AccessPage(this, ui, firstRun = !store.firstRunDone)
            Screen.SETTINGS_ABOUT_DATA -> AboutDataPage(ui, providerDataShown = app.shelf.config.token != null)
            Screen.CALIBRATION -> CalibrationPage(
                this,
                if (store.firstRunDone) CalibrationMode.RECALIBRATE else CalibrationMode.FIRST_RUN,
                store.wall,
                ::newUi,
            )
            Screen.HOW_TO -> HowToPage(this, ui, firstRun = !store.firstRunDone)
            Screen.SHELF -> ShelfPage(this, ui, shelfKind, spot?.order)
            Screen.MOVIE -> CardPage(this, ui, cardTitle!!)
            Screen.RTVE -> RtvePage(this, ui)
            Screen.CHANNELS -> ChannelsPage(this, ui)
            Screen.WINDOW -> {
                // No spot: opened from the tile, not come back to.
                if (spot == null) app.windowList.open()
                WindowPage(this, ui, spot?.order)
            }
            Screen.SETUP -> SetupPage(this, ui, setupMode)
            Screen.ADD_CHANNELS -> SourcesPage(this, ui)
            Screen.SAVER, Screen.SAVER_SCENE, Screen.SAVER_LIGHT, Screen.SAVER_TIME,
            Screen.SAVER_MUSIC, Screen.SAVER_OVERLAY, Screen.SAVER_NET,
            -> SaverPage(this, ui, screen)
            Screen.SETTINGS_HA -> HaPage(this, ui, details = false)
            Screen.SETTINGS_HA_DETAILS -> HaPage(this, ui, details = true)
            Screen.SETUP_HA -> HaSetupPage(this, ui)
        }
    }

    private fun homePage(): HomePage {
        app.posters.clear()
        // Tiles chosen or removed since the model was built are taken now, at this open.
        val tiles = app.ha.tileSpecs()
        val drawn = model.room.filterIsInstance<HaTileItem>()
        if (drawn.map { Triple(it.tileId, it.label, it.confirm) } != tiles.map { Triple(it.tileId, it.label, it.confirm) }) {
            modelStale = true
        }
        if (modelStale) {
            modelStale = false
            val rebuilt = buildHome()
            // "не сейчас" holds until the next settle: a rebuild must not bring up the next proposal.
            model = if (model.tipHidden && rebuilt.tip != null) rebuilt.copy(tip = model.tip, tipHidden = true) else rebuilt
        } else if (contentStale) {
            // Lists and feeds may have changed on a shelf screen; the Tip does not.
            model = model.copy(content = buildHome().content)
        }
        contentStale = false
        for (spec in tiles) model = model.withTileStatus("ha:${spec.tileId}", spec.status)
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

    fun installedPackages(): Set<String> = settled.apps.keys

    // ---- shelf ----

    fun openContent(item: ContentItem) {
        when (item.kind) {
            ContentKind.CONTINUE -> openShelf(ShelfKind.CONTINUE)
            ContentKind.WATCHLIST -> openShelf(ShelfKind.WATCHLIST)
            ContentKind.TRENDING -> if (item.setup) {
                openSetup(SetupMode.KEY)
            } else {
                // The fetch starts before the page is built, so the page knows one is running.
                refreshShelf(FeedKind.TMDB)
                openShelf(ShelfKind.TRENDS)
            }
            ContentKind.RTVE -> {
                refreshShelf(FeedKind.NOW_NEXT)
                refreshShelf(FeedKind.CATALOGUE)
                show(Screen.RTVE)
            }
            ContentKind.CHANNELS -> if (app.shelf.store.enabledSources.isEmpty()) {
                openSources()
            } else {
                show(Screen.CHANNELS)
                refreshShelf(FeedKind.PLAYLIST)
            }
            ContentKind.WINDOW -> {
                show(Screen.WINDOW)
                refreshWindowList()
            }
        }
    }

    private fun openShelf(kind: ShelfKind) {
        shelfKind = kind
        show(Screen.SHELF)
    }

    fun openTitle(title: ShelfTitle) {
        cardTitle = title
        show(Screen.MOVIE)
    }

    fun openSources() = show(Screen.ADD_CHANNELS)

    private fun openSetup(mode: SetupMode) {
        setupMode = mode
        show(Screen.SETUP)
    }

    fun openOwnPlaylist() = openSetup(SetupMode.PLAYLIST)

    fun openHaSetup() = show(Screen.SETUP_HA)

    /** «Показать» after the tiles were saved: Home, with them on it. */
    fun showHome() {
        nav = NavStack.EMPTY
        render(null)
    }

    /** «Показать» after tiles were saved: Home, and once ever how the tiles are used (R.29). */
    fun showTiles() {
        showHome()
        val store = app.haStore
        if (store.hinted) return
        val hint = HaTiles.hint(store.tiles) ?: return
        store.hinted = true
        post(hint, showNow = true)
    }

    /** An unlink is done: «Подробности» has nothing left to say, S4a says what became of the key. */
    fun closeHaDetails() {
        // Its cards are erased: Home must not go on offering one.
        cardsChanged()
        if (nav.top == Screen.SETTINGS_HA_DETAILS) back() else if (started && nav.top == null) render(page?.spot())
    }

    fun openSearch() = openSetup(SetupMode.SEARCH)

    fun openWeatherPlace() = openSetup(SetupMode.PLACE)

    fun openWindowView() = openSetup(SetupMode.WINDOW_VIEW)

    fun openWindowSearchSetup() = openSetup(SetupMode.WINDOW_SEARCH)

    /** An own view or a query was accepted: the setup screen closes and «Окно» shows the result under focus. */
    fun windowEntered(id: String) {
        if (nav.top != Screen.SETUP) return
        val pop = nav.pop() ?: return
        nav = pop.stack
        render(pop.below.copy(id = id))
    }

    /** The setup screen closes, and its server with it: «Готово», screen off, the screensaver, leaving the launcher. */
    fun leaveSetup() {
        if (nav.top == Screen.SETUP || nav.top == Screen.SETUP_HA) back()
    }

    fun searchEntered(query: String) {
        if (nav.top != Screen.SETUP) return
        val pop = nav.pop() ?: return
        search = SearchState(query)
        nav = pop.stack
        // The results are new: where the channel view stood says nothing about them.
        render(null)
        searchMore()
    }

    /** Reveals the rest of what was fetched, then asks for the next page: no result of a page is dropped (AC-19). */
    fun searchMore() {
        val state = search ?: return
        if (state.shown < state.titles.size) {
            state.shown = minOf(state.shown + SearchState.STEP, state.titles.size)
            (page as? RtvePage)?.onSearchChanged()
            return
        }
        if (state.loading && state.page > 0) return
        state.loading = true
        state.failed = false
        (page as? RtvePage)?.onSearchChanged()
        app.shelf.search(state.query, state.page + 1) { result ->
            if (search !== state) return@search
            state.loading = false
            if (result == null) {
                state.failed = true
            } else {
                state.page++
                state.hasMore = result.hasMore
                val before = state.titles.size
                state.titles = (state.titles + result.titles).distinctBy { it.key }
                state.shown = minOf(before + SearchState.STEP, state.titles.size)
            }
            (page as? RtvePage)?.onSearchChanged()
        }
    }

    /** [force]: the user asked, so the interval does not apply to a failing source. */
    fun refreshShelf(kind: FeedKind, force: Boolean = false) {
        if (force) app.shelf.retry(kind)
        app.shelf.refresh(kind, situation(), opened = true)
        (page as? HomePage)?.updateContent(buildHome().content)
    }

    /** A new list is for the next open; only the tile's count may change now (virtual-window AC-18). */
    private fun refreshWindowList() {
        app.windowList.refresh {
            contentStale = true
            if (started) (page as? HomePage)?.updateContent(buildHome().content)
        }
    }

    /** The network has appeared: offline tiles and headers are redrawn and what is stale is fetched (AC-7). */
    private fun networkBack() {
        app.shelf.retryFailed()
        val current = page
        if (current is WindowPage) {
            current.loadPictures()
        } else if (current is HomePage) {
            app.shelf.refreshDue(situation())
            current.updateContent(buildHome().content)
        } else if (current is RtvePage) {
            app.shelf.refresh(FeedKind.NOW_NEXT, situation(), opened = true)
            app.shelf.refresh(FeedKind.CATALOGUE, situation(), opened = true)
            current.onShelfChanged(FeedKind.NOW_NEXT)
        }
    }

    private fun shelfChanged(kind: FeedKind) {
        if (!started) return
        val current = page
        if (current is HomePage) current.updateContent(buildHome().content) else current?.onShelfChanged(kind)
    }

    private fun haChanged() {
        if (!started) return
        when (val current = page) {
            is HaPage -> current.bind()
            is HomePage -> {
                current.refreshStrip(StatusChips.build(statusInputs(), System.currentTimeMillis()).chips)
                current.updateTiles(app.ha.tileSpecs())
            }
            else -> Unit
        }
    }

    private fun tilesChanged() {
        if (started) (page as? HomePage)?.updateTiles(app.ha.tileSpecs())
    }

    /** What the refresh rules need to know about this moment (AC-21). */
    private fun situation(): Situation {
        val current = page
        val shelfFocused = if (current is HomePage) {
            current.shelfFocused
        } else {
            nav.top.let { it == Screen.SHELF || it == Screen.MOVIE || it == Screen.RTVE || it == Screen.CHANNELS }
        }
        val quiet = dreaming ||
            !getSystemService(PowerManager::class.java).isInteractive ||
            getSystemService(AudioManager::class.java).isMusicActive
        return Situation(firstFrameDrawn, resumed, shelfFocused, quiet)
    }

    /** Starts a shelf link; without its app, RTVE links become the Play Store page. True when the link itself started. */
    private fun openLink(link: ShelfLink, name: String): Boolean {
        val resolved = RtveLinks.resolve(link, installedPackages())
        if (!app.opener.link(resolved)) {
            failed(if (resolved != link) "Нет Play Маркета для RTVE Play" else "Не удалось открыть $name")
            return false
        }
        if (resolved != link) return false
        link.packageName?.let(::recordLaunch)
        return true
    }

    /** A live view is a launch of the YouTube app and nothing else (virtual-window AC-7). True when it started. */
    fun openWindow(view: WindowView): Boolean = openLink(WindowViews.link(view), "YouTube")

    /** YouTube's results for the query of the search row; recorded as a view is. True when it started. */
    fun openWindowSearch(): Boolean = openLink(WindowOwn.results(app.store.windowQuery), "YouTube")

    fun windowViewHidden() = post(Message(APP_SOURCE, "Вид скрыт. Вернуть — внизу списка"), showNow = true)

    fun openLive(channel: LiveChannel) {
        val link = RtveLinks.channel(channel.idAsset) ?: return
        openChannel(link, channel.idAsset, channel.name)
    }

    /** A live channel is a launch of that channel, not an entry of Продолжить (M-5). */
    private fun openChannel(link: ShelfLink, idAsset: String, name: String) {
        if (!openLink(link, name)) return
        launchedKey = "channel:$idAsset"
        val now = System.currentTimeMillis()
        val store = app.shelf.store
        store.channelLaunches =
            ChannelHistory.record(store.channelLaunches, ChannelLaunch(idAsset, name, now), app.store.suggestions, now)
    }

    fun openTitleLink(title: ShelfTitle, link: ShelfLink) {
        if (openLink(link, "«${title.name}»")) opened(title, link.packageName!!)
    }

    fun openTrailer(title: ShelfTitle, key: String) {
        val link = ShelfLinks.trailer(key) ?: return
        openTitleLink(title, link)
    }

    fun openProvider(title: ShelfTitle, provider: WatchProvider) {
        val pkg = provider.packageName ?: return
        if (openApp(pkg, provider.name)) opened(title, pkg)
    }

    private fun opened(title: ShelfTitle, pkg: String) {
        launchedKey = "title:${title.key}"
        val store = app.shelf.store
        store.continued = ContinueList.record(store.continued, title, pkg, System.currentTimeMillis())
        app.shelf.syncBackdrops()
    }

    fun toggleWatch(title: ShelfTitle) {
        val store = app.shelf.store
        val list = store.watchlist
        store.watchlist = if (list.any { it.title.key == title.key }) {
            Watchlist.remove(list, title.key)
        } else {
            Watchlist.add(list, title, System.currentTimeMillis())
        }
    }

    fun openStream(channel: Channel) {
        if (app.opener.link(StreamLink.of(channel))) return
        failed("Нет плеера: MX Player, VLC или Kodi")
    }

    /** OK on a shelf proposal: it opens what the card names and is recorded as if opened from the shelf. */
    private fun openProposal(tip: Tip, link: ShelfLink) {
        val store = app.shelf.store
        val title = (store.watchlist + store.continued).map { it.title }.firstOrNull { RtveLinks.of(it) == link }
        when {
            tip.key.startsWith("channel:") -> {
                val idAsset = tip.key.removePrefix("channel:")
                val name = store.channelLaunches.lastOrNull { it.idAsset == idAsset }?.name ?: tip.title
                openChannel(link, idAsset, name)
            }
            title != null -> openTitleLink(title, link)
            else -> openLink(link, "«${tip.title}»")
        }
    }

    // ---- Home actions ----

    /** BACK on the Tip is evidence: the same proposal is skipped for a day (D-A5). */
    fun dismissTip(tip: Tip) {
        app.store.dismissals = app.store.dismissals + Dismissal(tip.key, System.currentTimeMillis())
        app.shelf.store.backCounts = Leaving.afterBack(app.shelf.store.backCounts, tip.key)
        model = model.copy(tipHidden = true)
    }

    fun openChip(chip: StatusChip) {
        when (chip.target) {
            ChipTarget.LOG -> show(Screen.LOG)
            ChipTarget.CALIBRATION -> show(Screen.CALIBRATION)
            ChipTarget.HA_STATUS -> show(Screen.SETTINGS_HA)
            ChipTarget.NONE -> Unit
        }
    }

    fun openEndcap(kind: Endcap) {
        show(if (kind == Endcap.APPS) Screen.APPS else Screen.SETTINGS)
    }

    fun openApp(pkg: String, label: String): Boolean {
        if (!start(settled.apps[pkg], label)) return false
        recordLaunch(pkg)
        return true
    }

    /** A command of HA: [found] may be newer than the last settle. No habit evidence (D-8). */
    fun openFromHa(found: InstalledApp) {
        if (!start(found, settled.config.renames[found.packageName] ?: found.label)) return
        left(found.packageName)
        // Already covered, so no onStop is coming to write the Leave.
        if (!started) save()
    }

    private fun start(installed: InstalledApp?, label: String): Boolean {
        if (installed != null && app.opener.app(installed)) return true
        failed("Не удалось открыть $label")
        return false
    }

    /** What was opened is not proposed right after it is left, and HA hears of it. */
    private fun left(pkg: String) {
        launched = pkg
        app.ha.openedApp(pkg)
    }

    /** Opening an app from anywhere, the shelf included, feeds the dock and the habit evidence. */
    private fun recordLaunch(pkg: String) {
        left(pkg)
        val store = app.store
        if (settled.config.dock.isEmpty()) {
            store.grownDock = GrowingDock.add(store.grownDock, pkg, settled.apps.keys - settled.config.hidden)
        }
        val now = System.currentTimeMillis()
        store.events = UsageHistory.record(store.events, LaunchEvent(pkg, now), store.suggestions, now)
    }

    /** Hold OK on a grown dock tile: the following ones shift into its place. */
    private fun removeFromDock(item: AppItem) {
        val store = app.store
        val index = model.ids(Zone.DOCK).indexOf(item.id)
        store.grownDock = store.grownDock - item.packageName
        model = HomeBuilder.withDock(model, settled.config, settled.labels, store.grownDock)
        // Focus the app that moved into the place, else the previous one; «Приложения» when none is left.
        val next = index.coerceAtMost(model.dock.count { it is AppItem } - 1).coerceAtLeast(0)
        render(page?.spot()?.copy(id = model.ids(Zone.DOCK)[next], row = Zone.DOCK.name, index = next))
        post(Message(APP_SOURCE, "Убрано из дока: ${item.label}"), showNow = true)
    }

    fun openInput(input: LaunchAction.Input) {
        if (app.opener.input(input, settled.caps)) app.ha.selectedInput(input.name) else failed("Не удалось открыть ${input.label}")
    }

    /** `open_on_start` from `config.json`. The owner did not pick it just now: no habit evidence. */
    private fun launchOnStart() {
        val target = settled.config.openOnStart ?: return
        if (!resumed || nav.top != null || !app.store.firstRunDone) return
        when (target) {
            is LaunchAction.App -> {
                val pkg = target.packageName
                if (start(settled.apps[pkg], settled.labels[pkg] ?: pkg)) left(pkg)
            }
            is LaunchAction.Input -> openInput(target)
            is LaunchAction.Uri -> if (!app.opener.uri(target.uri)) failed("Не удалось открыть ${target.uri}")
        }
    }

    fun runTip(tip: Tip, asked: String? = null) {
        when (val action = tip.action) {
            is CardAction.Launch -> when (val target = action.action) {
                is LaunchAction.App -> openApp(target.packageName, settled.labels[target.packageName] ?: tip.title)
                is LaunchAction.Input -> openInput(target)
                is LaunchAction.Uri -> if (!app.opener.uri(target.uri)) failed("Не удалось открыть «${tip.title}»")
            }
            is CardAction.HaTile -> if (!pressTile(action.tileId, asked)) haFailed(HaCall.NOT_SENT)
            is TipAction.Resume -> {
                if (openApp(action.packageName, settled.labels[action.packageName] ?: tip.title)) {
                    app.media.resume(action.packageName)
                }
            }
            TipAction.ChooseApp -> show(Screen.APPS)
            is TipAction.Open -> openProposal(tip, action.link)
        }
    }

    /** OK on a Home Assistant tile or on a card that names one; false when nothing was sent. */
    fun pressTile(tileId: String, asked: String?): Boolean = app.ha.press(tileId, asked, ::haFailed)

    /** It says what went wrong and changes nothing (UX-R7). */
    private fun haFailed(result: HaCall) = failed(result.failure!!)

    // ---- settings ----

    fun settingsChanged() {
        modelStale = true
        render(page?.spot())
    }

    fun forgetHistory() {
        app.store.events = emptyList()
        app.store.dismissals = emptyList()
        // Мой список is the user's own and stays (M-6).
        app.shelf.store.continued = emptyList()
        app.shelf.store.channelLaunches = emptyList()
        // The pictures of what was in «Продолжить» go with it.
        app.shelf.syncBackdrops()
        modelStale = true
    }

    fun openSystemSettings() {
        if (!openSystemScreen(Intent(Settings.ACTION_SETTINGS))) failed("Не удалось открыть настройки Android")
    }

    /** In the launcher's own task, so BACK from it comes straight here and not to an older page of Settings. */
    private fun openSystemScreen(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    // ---- screensaver ----

    /** «Показать сейчас» and the other previews. */
    fun previewScreensaver(scene: String? = null, part: DayPart? = null) {
        startActivity(ScreensaverActivity.intent(this, preview = true, scene = scene, part = part))
    }

    /** The system screen of [id], from a row of «Заставка». */
    fun openSaverAccess(id: AccessId) {
        val row = app.access.rows().firstOrNull { it.id == id } ?: return
        openAccess(row, app.access.screen(row))
    }

    // ---- accesses ----

    fun openAccess(row: AccessRow, screen: SystemScreen) {
        accessOpened = row.id
        val intent = app.access.intent(screen)
        if (screen == SystemScreen.HOME_ROLE) {
            roleAsked = row to SystemClock.elapsedRealtime()
            // The role dialog has to know who is asking.
            try {
                startActivityForResult(intent!!, REQUEST_HOME_ROLE)
            } catch (e: ActivityNotFoundException) {
                roleAsked = null
                openWithoutRole(row)
            }
            return
        }
        // Never a dead OK: a screen that will not start gives way to Settings with the way written out.
        if (screen != SystemScreen.SETTINGS && intent != null && openSystemScreen(intent)) return
        if (row.id == AccessId.SCREENSAVER) {
            // No menu path to it is verified on the device, so none is written out.
            failed("Не удалось открыть экран заставки")
        } else {
            // A toast stays readable over Settings; queued twice, the long path stays up long enough to read.
            repeat(2) { Toast.makeText(this, AccessPage.menuPath(row), Toast.LENGTH_LONG).show() }
            openSystemSettings()
        }
    }

    /** A role dialog that closes at once was never shown (refused before): the chooser is opened instead. */
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQUEST_HOME_ROLE) return
        val (row, atMs) = roleAsked ?: return
        roleAsked = null
        if (resultCode == RESULT_OK || SystemClock.elapsedRealtime() - atMs >= ROLE_DIALOG_SHOWN_MS) return
        roleRefused = row
    }

    private fun openWithoutRole(row: AccessRow) {
        val rest = row.copy(screens = row.screens - SystemScreen.HOME_ROLE)
        openAccess(rest, app.access.screen(rest))
    }

    /** «Позже» or BACK on the first-run step goes to the next one. */
    fun leaveAccess() {
        if (app.store.firstRunDone) {
            back()
        } else {
            nav = NavStack.EMPTY.push(Screen.HOW_TO, Spot())
            render(null)
        }
    }

    fun finishCalibration(setting: WallSetting) {
        app.store.wall = setting
        modelStale = true
        if (app.store.firstRunDone) {
            back()
        } else {
            nav = NavStack.EMPTY.push(Screen.ACCESS, Spot())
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

    /** A message from Home Assistant: a card over Halo TV (AC-11); false leaves it to the journal alone. */
    private fun haMessage(message: Message): Boolean {
        if (MessageIntake.forMessage(homeVisible = inView) != Intake.ShowCard) return false
        post(message, showNow = true)
        return true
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

    /** Home Assistant pushed a card: announced if it says `now`; the Tip takes it when Home is next drawn. */
    fun cardsChanged() {
        if (!::settled.isInitialized) return
        settled.cards = app.cards()
        intakeCards(settled.cards, homeVisible = started && nav.top == null)
        modelStale = true
    }

    /**
     * `now` cards that are new: drawn while Home is in view, otherwise logged (D-A12). Cards without `now` wait for
     * the next settle and reach the screen only as a Tip. An announcement acts on nothing.
     */
    private fun intakeCards(cards: List<IntentCard>, homeVisible: Boolean) {
        val store = app.store
        val seen = store.seenCards
        val tileIds = app.ha.tileSpecs().filter { it.acts }.mapTo(HashSet()) { it.tileId }
        val intake = MessageIntake.cards(cards, seen, tileIds, homeVisible, System.currentTimeMillis())
        fun announce(card: IntentCard, showNow: Boolean) {
            val source = if (card.fromHa) HaCommands.SOURCE else CARD_SOURCE
            post(Message(source, "${card.title} · ${card.reason}"), showNow)
        }
        intake.shown.forEach { announce(it, showNow = true) }
        intake.logged.forEach { announce(it, showNow = false) }
        if (intake.seen != seen) store.seenCards = intake.seen
    }

    /** adb writes `cards.json` in place; a `now` card in it is shown while Home is in view. */
    @Suppress("DEPRECATION") // the File constructor starts at API 29; minSdk is 28
    private fun watchCards(): FileObserver? {
        val directory = app.files.directory ?: return null
        val observer = object : FileObserver(directory.path, CLOSE_WRITE or MOVED_TO) {
            override fun onEvent(event: Int, path: String?) {
                if (path != PushedFiles.CARDS) return
                runOnUiThread { intakeCards(app.cards(), homeVisible = started && nav.top == null) }
            }
        }
        observer.startWatching()
        return observer
    }

    companion object {
        /** Who a message is from when it is the launcher itself, and a pushed card. */
        const val APP_SOURCE = "Halo TV"
        const val CARD_SOURCE = "Подсказка"
        private const val FIRST_REFRESH_MS = 1_000L
        private const val REFRESH_TICK_MS = 60_000L
        private const val REQUEST_HOME_ROLE = 1
        private const val ROLE_DIALOG_SHOWN_MS = 700L
    }
}
