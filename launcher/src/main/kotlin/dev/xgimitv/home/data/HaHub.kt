package dev.xgimitv.home.data

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import dev.xgimitv.home.core.ha.LockPicture
import dev.xgimitv.home.core.ha.CheckOutcome
import dev.xgimitv.home.core.ha.DeviceFacts
import dev.xgimitv.home.core.ha.Diagnosis
import dev.xgimitv.home.core.ha.HaAddress
import dev.xgimitv.home.core.ha.HaCommand
import dev.xgimitv.home.core.ha.HaEntity
import dev.xgimitv.home.core.ha.HaCall
import dev.xgimitv.home.core.ha.HaFlows
import dev.xgimitv.home.core.ha.HaHttp
import dev.xgimitv.home.core.ha.HaLink
import dev.xgimitv.home.core.ha.HaReason
import dev.xgimitv.home.core.ha.HaRequest
import dev.xgimitv.home.core.ha.HaResponse
import dev.xgimitv.home.core.ha.HaScreen
import dev.xgimitv.home.core.ha.HaTile
import dev.xgimitv.home.core.ha.HaTiles
import dev.xgimitv.home.core.ha.HaSuggestions
import dev.xgimitv.home.core.ha.HaTokens
import dev.xgimitv.home.core.ha.Incoming
import dev.xgimitv.home.core.ha.LinkResult
import dev.xgimitv.home.core.ha.LinkState
import dev.xgimitv.home.core.ha.PushEffect
import dev.xgimitv.home.core.ha.PushSession
import dev.xgimitv.home.core.ha.Refusal
import dev.xgimitv.home.core.ha.Reporter
import dev.xgimitv.home.core.ha.TileBoard
import dev.xgimitv.home.core.ha.SocketRoute
import dev.xgimitv.home.core.ha.TokenAnswer
import dev.xgimitv.home.core.ha.UnlinkResult
import dev.xgimitv.home.core.home.HaTileSpec
import dev.xgimitv.home.core.home.PendingRequest
import dev.xgimitv.home.core.message.LogEntry
import dev.xgimitv.home.core.message.Message
import dev.xgimitv.home.core.setup.Secret
import java.io.IOException
import java.net.InetAddress
import java.net.URL

/** What a user of HA's websocket gets: where to connect and with what, or why not. */
sealed interface HaAccess {
    class Granted(val routes: List<SocketRoute>, val token: Secret, val webhookId: Secret) : HaAccess

    /** [reason] null: not linked. */
    class Refused(val reason: HaReason?) : HaAccess
}

/**
 * The link to Home Assistant for the life of the process. Every call to HA runs on its one thread, so link, unlink,
 * checks and reports never overlap. Public functions are for the main thread, and so are the callbacks, [onChange] and
 * the message sinks; [access] and [invalidateToken] are for any thread but the main one. It starts only when there is a
 * link, and does nothing while the screen is off beyond one last report that says so: the command channel is closed.
 */
class HaHub(
    private val context: Context,
    private val store: HaStore,
    private val journal: Store,
    /** Runs a command on the main thread; null when it did, else why not. */
    private val command: (HaCommand) -> Refusal?,
    /** A card of `command_suggest` with this id has just been stored; on the main thread. */
    private val suggested: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val handler by lazy { Handler(HandlerThread("halo-ha").apply { start() }.looper) }
    private val network by lazy { Network(context) }

    /** Presses only, so that one never waits behind a check or a report. */
    private val presses by lazy { Handler(HandlerThread("halo-ha-press").apply { start() }.looper) }

    /** Something S4a, the chips or the settings row show has changed. */
    var onChange: (() -> Unit)? = null

    /** What a tile says has changed; apart from [onChange], so a busy sensor redraws nothing but its tile. */
    var onTiles: (() -> Unit)? = null

    /** Home's: shows a message and logs it, if Halo TV is in view; false when it did neither. */
    var onMessage: ((Message) -> Boolean)? = null

    /** A running screensaver's: puts a message on the wall, without logging it. */
    var onWall: ((Message) -> Unit)? = null

    /** A check is running. */
    @Volatile
    var checking = false
        private set

    private var started = false

    /** The last unlink showed that the key is dead; S4a says it once. The main thread's. */
    var closedNow = false

    /** An unlink is on its way; the main thread's. */
    var unlinking = false
        private set

    @Volatile
    private var screenOn = true

    // What is on the screen, followed also while there is no link, so that a new one starts right; the main thread's.
    private var dreaming = false
    private var savers = 0
    private var inFront = false

    /** The HA thread's, like the two below. */
    private var state: LinkState? = null

    private var reporter: Reporter? = null

    /** The sealed link last opened, so that a report a minute does not go to the Keystore, and its access token. */
    private class Session(val sealed: String, val link: HaLink, val tokens: HaTokens)

    private var cached: Session? = null

    // The command channel; the HA thread's.
    private var push: PushSession? = null
    private var socket: HaSocket? = null
    private var socketToken = Secret("")

    /** The open channel also carries tile states. */
    private var watching = false

    /** The tile states; the main thread's, read from the store when first asked. */
    private var cachedBoard: TileBoard? = null
    private val board get() = cachedBoard ?: TileBoard.decode(store.board).also { cachedBoard = it }
    private val saveTask = Runnable { saveBoard() }

    /** Counts the failed attempts, to take the next address. */
    private var routeAt = 0

    private val connectTask = Runnable { connect() }

    private val tickTask = Runnable { push?.let { apply(it.tick(SystemClock.elapsedRealtime())) } }

    private val checkTask = Runnable { check() }

    private val pumpTask = Runnable { pump() }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    val now = SystemClock.elapsedRealtime()
                    val showing = showing()
                    handler.post {
                        reporter?.screen(showing, now)
                        // The check pumps once HA is reached; the network is often not up yet.
                        state = state?.resetBackoff()
                        check()
                        reconnect()
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    handler.removeCallbacks(checkTask)
                    handler.removeCallbacks(pumpTask)
                    tell { screen(HaScreen.OFF, it) }
                    handler.post { dropChannel() }
                }
                Intent.ACTION_DREAMING_STARTED -> {
                    dreaming = true
                    screenChanged()
                }
                Intent.ACTION_DREAMING_STOPPED -> {
                    dreaming = false
                    screenChanged()
                }
            }
        }
    }

    fun start() {
        if (started) return
        started = true
        screenOn = context.getSystemService(PowerManager::class.java).isInteractive
        context.registerReceiver(
            screen,
            IntentFilter(Intent.ACTION_SCREEN_ON).apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_DREAMING_STARTED)
                addAction(Intent.ACTION_DREAMING_STOPPED)
            },
        )
        network.watch(::checkAfresh)
        report()
    }

    /** A new [Reporter] for a new link, and a check, which sends its first report. */
    private fun report() {
        val showing = showing()
        val front = inFront
        val now = SystemClock.elapsedRealtime()
        handler.post {
            val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
            reporter = Reporter(version, showing).apply { if (front) front(now) }
        }
        if (screenOn) checkAfresh()
    }

    /** Halo TV opened [packageName]. */
    fun openedApp(packageName: String) = tell { openedApp(packageName, it) }

    /** Halo TV switched to the input [name]. */
    fun selectedInput(name: String) = tell { selectedInput(name, it) }

    /** The process was started again while [packageName], opened by Halo TV, was still in front. */
    fun wasOpened(packageName: String) = tell { wasOpened(packageName) }

    /** Halo TV is in front. */
    fun front() {
        inFront = true
        tell { front(it) }
    }

    /** Halo TV left the front with the screen on. */
    fun covered() {
        inFront = false
        tell { covered() }
    }

    /** Our screensaver started or stopped. */
    fun saver(running: Boolean) {
        savers += if (running) 1 else -1
        screenChanged()
    }

    private fun showing(): HaScreen = when {
        !screenOn -> HaScreen.OFF
        dreaming || savers > 0 -> HaScreen.SCREENSAVER
        else -> HaScreen.ON
    }

    private fun screenChanged() {
        val showing = showing()
        tell { screen(showing, it) }
    }

    /** Hands an event, with the time it happened, to the reporter and sends what is due. Nothing when not linked. */
    private fun tell(event: Reporter.(nowMs: Long) -> Unit) {
        if (!started) return
        val now = SystemClock.elapsedRealtime()
        handler.post {
            reporter?.event(now)
            pump()
        }
    }

    private fun stop() {
        if (!started) return
        started = false
        context.unregisterReceiver(screen)
        network.unwatch()
        handler.removeCallbacks(checkTask)
        handler.removeCallbacks(pumpTask)
        handler.removeCallbacks(connectTask)
        handler.removeCallbacks(tickTask)
    }

    /** Now, with the backoff started over: the screen is on, the network is back or «Проверить сейчас». */
    fun checkAfresh() {
        handler.post {
            state = state?.resetBackoff()
            handler.removeCallbacks(checkTask)
            check()
            reconnect()
        }
    }

    /** Whether there is a Home Assistant at [base]; asked before the phone is sent to sign in there. */
    fun reach(base: String, done: (Boolean) -> Unit) {
        handler.post {
            val ok = HaFlows.reach(http, base)
            main.post { done(ok) }
        }
    }

    /**
     * Exchanges [code] and registers; [done] gets null or why not. When the setup screen was left meanwhile, told by
     * [wanted], nothing is kept.
     */
    fun link(base: String, clientId: String, code: Secret, wanted: () -> Boolean, done: (HaReason?) -> Unit) {
        handler.post {
            val old = store.link?.let(HaVault::open)
            val failure = when (val result = HaFlows.link(http, base, clientId, code, device())) {
                is LinkResult.Failed -> result.reason
                is LinkResult.Linked -> {
                    val sealed = if (wanted()) HaVault.seal(result.link) else null
                    if (sealed == null) {
                        HaFlows.revoke(http, listOf(base), result.link.refreshToken)
                        HaReason.NO_ANSWER
                    } else {
                        val cleartext = base.startsWith("http://")
                        // The old channel belongs to the old webhook id.
                        forgetChannel()
                        store.linked(sealed, base, System.currentTimeMillis(), Diagnosis(cleartext = cleartext))
                        state = LinkState()
                        null
                    }
                }
            }
            main.post {
                if (failure == null) closedNow = false
                done(failure)
                if (failure == null) {
                    if (started) report() else start()
                    onChange?.invoke()
                }
            }
            // The replaced link's token leaves the user's profile.
            if (failure == null && old != null) HaFlows.revoke(http, listOf(old.base), old.refreshToken)
        }
    }

    /** Home's tiles as they stand now; for the main thread. */
    fun tileSpecs(nowMs: Long = System.currentTimeMillis()): List<HaTileSpec> =
        if (store.linked) HaTiles.specs(store.tiles, board, nowMs) else emptyList()

    /** Whether OK on the tile would send anything now; for the main thread, like [press]. */
    fun canPress(tileId: String): Boolean = store.linked && board.canPress(tileId, store.tiles)

    /** What OK on the tile would call now, and whether it takes two OKs; for the main thread, like [press]. */
    fun action(tileId: String): String? = board.action(tileId)

    fun lockPicture(tileId: String): LockPicture = board.lockPicture(tileId)

    fun confirmRequired(tileId: String): Boolean = board.confirmRequired(tileId, store.tiles)

    /**
     * Sends what OK on a chosen tile does; false when nothing is sent. [asked] is the action the person saw at that OK:
     * a cover or a lock is sent only with it, and the call takes it as it is. [failed] runs on the main thread when HA did not
     * take it, and a check follows (D-17).
     */
    fun press(tileId: String, asked: String?, failed: (HaCall) -> Unit): Boolean {
        if (!store.linked || !board.press(tileId, store.tiles, System.currentTimeMillis(), asked)) return false
        onTiles?.invoke()
        val pressedMs = SystemClock.elapsedRealtime()
        presses.post {
            // A press that waited this long behind another is dropped: nobody expects it to act any more.
            val waited = SystemClock.elapsedRealtime() - pressedMs
            val link = if (waited < PendingRequest.TIMEOUT_MS && !store.relinkNeeded) session()?.link else null
            val result = link?.let { HaFlows.call(http, it, tileId, asked) } ?: HaCall.NOT_SENT
            val ok = result == HaCall.OK
            main.post {
                board.answered(tileId, ok, System.currentTimeMillis())
                onTiles?.invoke()
                if (ok) {
                    main.postDelayed({ onTiles?.invoke() }, TileBoard.SENT_MS)
                } else {
                    failed(result)
                    handler.post { check() }
                }
            }
        }
        return true
    }

    /** What the picker can offer; [done] gets null when the list did not arrive. */
    fun entities(done: (List<HaEntity>?) -> Unit) {
        handler.post {
            val entities = session()?.link?.let { HaFlows.entities(http, it) }
            main.post { done(entities) }
        }
    }

    /** Stores the chosen tiles and subscribes to their states; false when nothing was stored. */
    fun saveTiles(tiles: List<HaTile>): Boolean {
        if (!store.linked || !store.saveTiles(tiles)) return false
        handler.post { reconnect() }
        return true
    }

    /** Does nothing while an unlink is running: a second one would find no link and report the key as still working. */
    fun unlink(done: () -> Unit) {
        if (unlinking) return
        unlinking = true
        handler.post {
            handler.removeCallbacks(checkTask)
            handler.removeCallbacks(pumpTask)
            reporter = null
            forgetChannel()
            val link = store.link?.let(HaVault::open)
            val deleted = store.relinkNeeded && store.diagnosis.error == HaReason.DEVICE_DELETED
            val result = if (link == null) {
                // Nothing can be asked of HA without the key, so nothing is proved.
                UnlinkResult.KEY_STILL_WORKS
            } else {
                HaFlows.unlink(http, link, device(), deleted) {}
            }
            store.unlinked(keyLeftOpen = result == UnlinkResult.KEY_STILL_WORKS)
            forgetSession()
            HaVault.forget()
            state = null
            main.post {
                unlinking = false
                cachedBoard = null
                closedNow = result != UnlinkResult.KEY_STILL_WORKS
                stop()
                done()
                onChange?.invoke()
            }
        }
    }

    private fun check() {
        handler.removeCallbacks(checkTask)
        // The network can return in standby; turning the screen on checks again (AC-10).
        if (!screenOn) return
        if (!store.linked) return
        val before = state ?: LinkState(relinkNeeded = store.relinkNeeded)
        if (before.relinkNeeded) return
        val link = session()?.link
        if (link == null) {
            store.relinkNeeded = true
            changed()
            return
        }
        checking = true
        changed()
        val outcome = HaFlows.check(http, link, before, SystemClock.elapsedRealtime())
        val now = System.currentTimeMillis()
        state = outcome.state
        store.diagnosis = store.diagnosis.after(outcome, now)
        store.relinkNeeded = outcome.state.relinkNeeded
        store.offlineSinceMs = if (outcome.sent != null) null else store.offlineSinceMs ?: now
        checking = false
        changed()
        if (outcome.state.relinkNeeded) dropChannel()
        if (outcome.sent != null) {
            reporter?.online()
            pump()
            return
        }
        val retry = outcome.state.retryDelayMs
        if (retry != null && screenOn) handler.postDelayed(checkTask, retry)
    }

    /** Sends what is due and comes back when the next thing is. A report that does not arrive starts a check (D-17). */
    private fun pump() {
        handler.removeCallbacks(pumpTask)
        val reporter = reporter ?: return
        if (store.relinkNeeded) return
        val report = reporter.next(SystemClock.elapsedRealtime(), ::freeRamMb)
        if (report != null) {
            val link = session()?.link ?: return
            val result = HaFlows.report(http, link, report)
            reporter.delivered(report, result, SystemClock.elapsedRealtime())
            if (result.sensors || result.events > 0) {
                val sent = CheckOutcome(LinkState(), result.route, result.cleartext, null)
                store.diagnosis = store.diagnosis.after(sent, System.currentTimeMillis())
                store.offlineSinceMs = null
                changed()
            }
            val incomplete = report.sensors != null && !result.sensors || result.events < report.events.size
            // A failed last report is not an error: the network goes down with the screen (D-12).
            if (incomplete && !report.lastGasp) {
                check()
                return
            }
        }
        val at = reporter.wakeAtMs() ?: return
        handler.postDelayed(pumpTask, maxOf(0, at - SystemClock.elapsedRealtime()))
    }

    @Synchronized
    private fun session(): Session? {
        val sealed = store.link ?: return null
        cached?.let { if (it.sealed == sealed) return it }
        val link = HaVault.open(sealed) ?: return null
        val tokens = HaTokens(SystemClock::elapsedRealtime) { HaFlows.access(http, link) }
        return Session(sealed, link, tokens).also { cached = it }
    }

    @Synchronized
    private fun forgetSession() {
        cached = null
    }

    /** For a socket to HA, also in a process that has just started. Blocking. */
    fun access(): HaAccess {
        if (!store.linked) return HaAccess.Refused(null)
        val session = session().takeUnless { store.relinkNeeded }
            ?: return HaAccess.Refused(HaReason.SIGN_IN_REJECTED)
        return when (val answer = session.tokens.access()) {
            is TokenAnswer.Failed -> HaAccess.Refused(answer.reason)
            is TokenAnswer.Tokens -> {
                val link = session.link
                val routes = HaAddress.socketBases(link.base, link.remoteUi).map(HaAddress::socket)
                HaAccess.Granted(routes, answer.access, link.webhookId)
            }
        }
    }

    /** HA refused the token [access] gave. */
    fun invalidateToken() {
        session()?.tokens?.invalidate()
    }

    /** Opens the command channel unless it is open or there is no use in it. */
    private fun connect() {
        handler.removeCallbacks(connectTask)
        if (!screenOn || socket != null || store.relinkNeeded) return
        val link = session()?.link ?: return
        val push = push ?: PushSession(link.webhookId).also { push = it }
        val tiles = store.tiles.map { it.entityId }
        watching = tiles.isNotEmpty()
        push.connecting(SystemClock.elapsedRealtime(), tiles)
        when (val access = access()) {
            is HaAccess.Refused ->
                apply(push.closed(access.reason ?: HaReason.CHANNEL_NOT_OPENED, SystemClock.elapsedRealtime()))
            is HaAccess.Granted -> {
                socketToken = access.token
                socket = HaSocket(access.routes[routeAt % access.routes.size], ::socketText, ::socketClosed)
                    .also { it.open() }
                scheduleTick()
            }
        }
    }

    /** The socket's reader thread; what a socket already given up says is dropped. */
    private fun socketText(from: HaSocket, text: String) {
        handler.post {
            if (from !== socket) return@post
            push?.let { apply(it.received(text, socketToken, SystemClock.elapsedRealtime())) }
            if (watching) {
                // Kept for the age of the tiles, should the process die with the channel open.
                val now = System.currentTimeMillis()
                main.post { if (board.alive(now)) saveBoard() }
            }
        }
    }

    private fun socketClosed(from: HaSocket, reason: HaReason) {
        handler.post {
            if (from !== socket) return@post
            push?.let { apply(it.closed(reason, SystemClock.elapsedRealtime())) }
        }
    }

    private fun apply(effects: List<PushEffect>) {
        for (effect in effects) {
            when (effect) {
                is PushEffect.Send -> socket?.send(effect.text.value)
                is PushEffect.SignedIn -> {
                    store.diagnosis = store.diagnosis.signedIn(effect.name, effect.admin)
                    changed()
                }
                PushEffect.ChannelUp -> {
                    store.diagnosis = store.diagnosis.channelUp(System.currentTimeMillis())
                    changed()
                }
                is PushEffect.Received -> received(effect.incoming)
                is PushEffect.Tiles -> {
                    val now = System.currentTimeMillis()
                    main.post {
                        board.apply(effect.update, now)
                        saveBoard()
                        onTiles?.invoke()
                    }
                }
                PushEffect.TokenRejected -> invalidateToken()
                is PushEffect.Down -> {
                    dropSocket()
                    routeAt++
                    store.diagnosis = store.diagnosis.channelDown(effect.reason, System.currentTimeMillis())
                    if (effect.reason == HaReason.SIGN_IN_REJECTED) {
                        // Kept in the sending side's state too, or its next check would take it back.
                        state = (state ?: LinkState()).onFailure(effect.reason)
                        store.relinkNeeded = true
                    }
                    changed()
                    effect.retryAfterMs?.let { handler.postDelayed(connectTask, it) }
                }
            }
        }
        scheduleTick()
    }

    private fun received(incoming: Incoming) {
        val now = System.currentTimeMillis()
        when (incoming) {
            is Incoming.Text -> {
                store.diagnosis = store.diagnosis.received(null, now)
                deliver(incoming.message)
            }
            is Incoming.Command -> {
                store.diagnosis = store.diagnosis.received(incoming.name, now)
                run(incoming.action)
            }
            is Incoming.Suggest -> {
                store.diagnosis = store.diagnosis.received("command_suggest", now)
                // On this thread, as unlink is: a card cannot be written back after the link is gone.
                store.suggestions = HaSuggestions.add(store.suggestions, incoming, now)
                main.post { suggested(incoming.card.id) }
            }
            Incoming.Ignored -> {
                Log.i(TAG, "a push was ignored")
                return
            }
        }
        changed()
    }

    /** Every message ends up in Журнал, with or without an activity; the one writer of it is the main thread. */
    private fun deliver(message: Message) {
        main.post { show(message) }
    }

    private fun show(message: Message) {
        val wall = onWall
        if (wall != null || onMessage?.invoke(message) != true) log(message)
        wall?.invoke(message)
    }

    private fun log(message: Message) {
        journal.log = journal.log.add(LogEntry(System.currentTimeMillis(), message.source, message.text))
    }

    private fun run(action: HaCommand) {
        main.post {
            val refusal = command(action) ?: return@post
            if (refusal.asCard) show(refusal.message) else log(refusal.message)
        }
    }

    private fun scheduleTick() {
        handler.removeCallbacks(tickTask)
        val at = push?.wakeAtMs() ?: return
        handler.postDelayed(tickTask, maxOf(0, at - SystemClock.elapsedRealtime()))
    }

    private fun dropSocket() {
        val open = socket ?: return
        open.close()
        socket = null
        if (!watching) return
        val now = System.currentTimeMillis()
        main.post {
            board.lost(now)
            saveBoard()
            onTiles?.invoke()
        }
    }

    /** At most one write in 30 s while values change; the main thread's. */
    private fun saveBoard() {
        main.removeCallbacks(saveTask)
        if (!store.linked) return
        val now = System.currentTimeMillis()
        val wait = board.saveInMs(now) ?: return
        if (wait == 0L) store.board = board.save(now) else main.postDelayed(saveTask, wait)
    }

    /** We close it: nothing is recorded. */
    private fun dropChannel() {
        handler.removeCallbacks(connectTask)
        handler.removeCallbacks(tickTask)
        push?.stop()
        dropSocket()
    }

    /** The link is gone or replaced. */
    private fun forgetChannel() {
        dropChannel()
        push = null
        routeAt = 0
    }

    /** Now, with the backoff started over. */
    private fun reconnect() {
        dropChannel()
        push?.resetBackoff()
        connect()
    }

    private fun freeRamMb(): Long {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        return memory.availMem shr 20
    }

    private fun changed() {
        main.post { onChange?.invoke() }
    }

    private fun device() = DeviceFacts(
        androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID),
        appVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        osVersion = Build.VERSION.RELEASE,
    )

    private val http = HaHttp { request -> send(request) }

    private fun send(request: HaRequest): HaResponse {
        // `http://` goes to the home network only, whatever a name resolves to there.
        if (request.url.startsWith("http://")) {
            try {
                if (!InetAddress.getAllByName(URL(request.url).host).all(::isPrivate)) {
                    return HaResponse.failed(HaReason.NO_ANSWER)
                }
            } catch (e: IOException) {
                // Also an address that does not parse: nothing here may throw on the HA thread.
                return HaResponse.failed(haReason(e))
            }
        }
        val headers = buildMap {
            if (request.method == "POST") put("Content-Type", request.contentType)
            request.bearer?.let { put("Authorization", "Bearer ${it.value}") }
        }
        val answer = Web.send(request.method, request.url, request.body, headers, CAP, DEADLINE_MS)
        val error = answer.error ?: return HaResponse(answer.status, answer.body)
        return HaResponse.failed(haReason(error))
    }

    private companion object {
        const val TAG = "halo-ha"
        /** The list of entities is the longest answer: HA renders up to 256 KiB of template. */
        const val CAP = 512 * 1024

        /** AC-2: no call takes longer. */
        const val DEADLINE_MS = 3_000
    }
}
