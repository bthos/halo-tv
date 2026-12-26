package dev.xgimitv.home.saver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import dev.xgimitv.home.HaloApp
import dev.xgimitv.home.core.message.Message
import dev.xgimitv.home.core.screensaver.CardSelector
import dev.xgimitv.home.core.screensaver.ClockSpot
import dev.xgimitv.home.core.screensaver.ContextPick
import dev.xgimitv.home.core.screensaver.CoverArt
import dev.xgimitv.home.core.screensaver.DayPart
import dev.xgimitv.home.core.screensaver.DayParts
import dev.xgimitv.home.core.screensaver.Fades
import dev.xgimitv.home.core.screensaver.KeyOutcome
import dev.xgimitv.home.core.screensaver.Look
import dev.xgimitv.home.core.screensaver.Looks
import dev.xgimitv.home.core.screensaver.Lrclib
import dev.xgimitv.home.core.screensaver.LyricsPicker
import dev.xgimitv.home.core.screensaver.LyricsSlot
import dev.xgimitv.home.core.screensaver.LyricsView
import dev.xgimitv.home.core.screensaver.MusicState
import dev.xgimitv.home.core.screensaver.NetFeature
import dev.xgimitv.home.core.screensaver.NetworkGate
import dev.xgimitv.home.core.screensaver.NetworkLimits
import dev.xgimitv.home.core.screensaver.Notice
import dev.xgimitv.home.core.screensaver.NoticeBoard
import dev.xgimitv.home.core.screensaver.NoticeTiming
import dev.xgimitv.home.core.screensaver.OffPath
import dev.xgimitv.home.core.screensaver.RunLimit
import dev.xgimitv.home.core.screensaver.SaverKey
import dev.xgimitv.home.core.screensaver.SceneContext
import dev.xgimitv.home.core.screensaver.SceneId
import dev.xgimitv.home.core.screensaver.ScenePlan
import dev.xgimitv.home.core.screensaver.SceneRouter
import dev.xgimitv.home.core.screensaver.ScreensaverSettings
import dev.xgimitv.home.core.screensaver.Song
import dev.xgimitv.home.core.screensaver.WakeKeys
import dev.xgimitv.home.core.screensaver.WeatherRules
import dev.xgimitv.home.core.shelf.Backdrops
import dev.xgimitv.home.core.system.LauncherIds
import dev.xgimitv.home.core.theme.Theme
import dev.xgimitv.home.core.tip.TipContext
import dev.xgimitv.home.core.tip.TipEnv
import dev.xgimitv.home.data.Media
import dev.xgimitv.home.data.NowPlaying
import dev.xgimitv.home.data.Web
import dev.xgimitv.home.data.cards
import dev.xgimitv.home.data.tipContext
import dev.xgimitv.home.ui.SaverPage
import dev.xgimitv.home.ui.Ui
import java.time.ZoneId
import java.util.Date

/**
 * One run of the screensaver, the same for both hosts (AC-4): once a second it reads the sessions, asks `:core` what
 * to show and draws it. History, cards, settings and the context are read once, at [start]. Everything it holds is
 * released by [stop].
 */
class SaverEngine(
    private val context: Context,
    private val app: HaloApp,
    private val host: Host,
    private val options: Options = Options(),
) {
    interface Host {
        /** The run is over: finish. */
        fun end()
    }

    /** [preview] is «Показать сейчас»; [tweak] changes the settings for it; [part] shows it as that day part. */
    class Options(
        val preview: Boolean = false,
        val tweak: (ScreensaverSettings) -> ScreensaverSettings = { it },
        val part: DayPart? = null,
    )

    val view = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }

    private val handler = Handler(Looper.getMainLooper())
    private val keys = WakeKeys()
    private var run: Run? = null
    private var onWall: ((Message) -> Unit)? = null
    private var endForCommand: (() -> Unit)? = null

    fun start() {
        if (run != null) return
        guard {
            val next = Run()
            run = next
            // «Показать сейчас» is a look at it, not the screensaver.
            if (!options.preview) app.ha.saver(running = true)
            onWall = next::message
            app.ha.onWall = onWall
            endForCommand = host::end
            app.endSaver = endForCommand
            next.begin()
        }
    }

    /** False for a key the system handles itself; every other key is swallowed whole (AC-5). */
    fun key(event: KeyEvent): Boolean {
        val code = event.keyCode
        // HOME is the system's to act on, but it wakes too.
        if (code == KeyEvent.KEYCODE_HOME) noteWake()
        if (code in SYSTEM_KEYS) return false
        if (event.repeatCount > 0) return true
        val kind = when (code) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> SaverKey.OK
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> SaverKey.BACK
            else -> SaverKey.OTHER
        }
        val current = run
        val prompt = (current?.board?.notice as? Notice.Prompt)?.variant
        when (keys.onKey(code, kind, event.action == KeyEvent.ACTION_DOWN, prompt)) {
            KeyOutcome.WAKE -> {
                noteWake()
                host.end()
            }
            KeyOutcome.DISMISS_PROMPT -> current?.dismissPrompt()
            KeyOutcome.SCREEN_OFF, KeyOutcome.OPEN_POWER_MENU -> {
                app.saver.displayOff.run()
                host.end()
            }
            null -> Unit
        }
        return true
    }

    private fun noteWake() {
        if (!options.preview && run?.board?.notice is Notice.Card) app.saver.cardWakeAtMs = SystemClock.elapsedRealtime()
    }

    fun stop() {
        if (run != null && !options.preview) app.ha.saver(running = false)
        if (onWall != null && app.ha.onWall === onWall) app.ha.onWall = null
        onWall = null
        if (endForCommand != null && app.endSaver === endForCommand) app.endSaver = null
        endForCommand = null
        run?.end()
        run = null
        view.removeAllViews()
    }

    /** A screensaver that cannot run goes away, so the system returns to what was there (AC-17). */
    private inline fun guard(block: () -> Unit) {
        try {
            block()
        } catch (e: RuntimeException) {
            give(e)
        } catch (e: OutOfMemoryError) {
            give(e)
        }
    }

    private fun give(e: Throwable) {
        Log.w(TAG, "the screensaver cannot go on: ${e.javaClass.simpleName} at ${e.stackTrace.firstOrNull()}")
        host.end()
    }

    private inner class Run {
        private val config = app.files.config()
        private val settings = options.tweak(app.saver.settings(config))
        private val zone = ZoneId.systemDefault()
        private val theme = app.store.theme.takeIf { it.dir > 0 } ?: Theme.EMBER
        private val floor = app.store.wall.floor
        private val ui = Ui(context, app.fonts, theme, floor)
        private val startMs = System.currentTimeMillis()
        private val seed = (startMs % 100_000).toInt()

        private val apps = app.catalog.load()
        private val labels = apps.mapValues { (pkg, installed) -> config.renames[pkg] ?: installed.label }
        private var pick: ContextPick? = app.saver.context(config, labels, startMs)
        private val tip: TipContext
        private val tipEnv = TipEnv(installed = labels, excluded = config.hidden + LauncherIds.PACKAGE)

        private val sessions: Media.SessionWatch
        private var music = MusicState()
        private var playing: NowPlaying? = null

        private var ready: Set<SceneId> = emptySet()

        private val broken = HashSet<SceneId>()

        /** One photograph for the whole run, taken only if the glass needs it. */
        private val rainPhoto by lazy { app.saver.nextRainPhoto() }
        private var limit = RunLimit(startMs)
        private val path: OffPath = app.saver.displayOff.path()

        var board = NoticeBoard(startMs, zone, timing = if (options.preview) NoticeTiming.PREVIEW else NoticeTiming())
            private set

        private var fromLook: Look? = null
        private var toLook: Look? = null
        private var lookSinceMs = startMs
        private var cap = 0f

        private val sceneLayer = FrameLayout(context)
        private val overlayLayer = FrameLayout(context)
        private val noticeLayer = FrameLayout(context)
        private val curtain = View(context).apply { setBackgroundColor(Color.BLACK) }
        private val curtainFade = Fade(curtain)
        private var ending = false

        private var scene: Scene? = null
        private var sceneKey: SceneKey? = null
        private var sceneSinceMs = startMs
        private var leaving: Pair<Scene, Fade>? = null

        private val clock: ClockView
        private val receipt: ReceiptView
        private val weather: WeatherOverlay
        private val timeFormat = DateFormat.getTimeFormat(context)

        /** What this run may ask of the network; the request itself passes the app's gate. */
        private val gate = NetworkGate { settings.network }

        private val lyrics = LyricsSlot()
        private var song: Song? = null
        private var songSinceMs = 0L
        private val lyricsBeat = Runnable { guard(::showLyrics) }

        private var notice: Notice? = null
        private var noticeView: View? = null
        private var noticeFade: Fade? = null

        private var ticks = 0
        private val beat = Runnable { guard(::tick) }

        init {
            app.shelf.pushed = config.shelf
            tip = app.tipContext(startMs, cards = app.cards(), paused = app.media.paused())
            val design = FrameLayout.LayoutParams(ui.px(1920), ui.px(1080), android.view.Gravity.CENTER)
            view.removeAllViews()
            view.addView(sceneLayer, FrameLayout.LayoutParams(-1, -1))
            view.addView(overlayLayer, design)
            view.addView(noticeLayer, FrameLayout.LayoutParams(design))
            view.addView(curtain, FrameLayout.LayoutParams(-1, -1))
            clock = ClockView(ui, overlayLayer)
            receipt = ReceiptView(ui, overlayLayer)
            weather = WeatherOverlay(ui, overlayLayer)
            sessions = app.media.watchSessions()
        }

        fun begin() {
            refreshClips()
            tick()
            // The first frame is black; the scene comes out of it (AC-9a).
            curtainFade.to(0f, Fades.START_MS)
        }

        fun end() {
            handler.removeCallbacks(beat)
            handler.removeCallbacks(lyricsBeat)
            weather.dispose()
            app.saver.clips.cancel()
            sessions.close()
            curtainFade.cancel()
            receipt.dispose()
            noticeFade?.cancel()
            dropLeaving()
            scene?.dispose()
            scene = null
        }

        /** From Home Assistant; drawn at the next tick if the switch allows and the slot is free. */
        fun message(message: Message) {
            board = board.message(message, System.currentTimeMillis(), settings)
        }

        fun dismissPrompt() {
            board = board.dismissPrompt()
            showNotice()
        }

        private fun refreshClips() {
            ready = app.saver.clips.plan().ready
        }

        private fun tick() {
            val now = System.currentTimeMillis()
            val heard = sessions.current()
            music = music.reduce(heard.map { it.track }, now)
            val musicActive = music.active(now)
            music.track?.let { track ->
                playing = heard.firstOrNull { it.track == track } ?: playing
            }
            val part = options.part ?: DayParts.at(now, zone, settings.schedule)
            val scenePart = options.part ?: DayParts.sceneAt(now, startMs, zone, settings.schedule)
            val plan = SceneRouter.route(
                SceneContext(now, zone, settings, pick, music, broken, ready, forcedPart = scenePart),
            )

            limit = limit.tick(now, musicActive)
            val remaining = limit.remainingMs(now, part, settings)
            if (remaining != null && remaining <= 0) {
                app.saver.ranOut = true
                host.end()
                return
            }
            fadeOut(remaining != null && remaining <= END_FADE_MS)

            updateLook(part, now)
            render(plan, now)

            val card = CardSelector.card(tip.copy(nowMs = now), tipEnv, part, musicActive, settings)
            board = board.tick(now, card, music, settings, path)
            if (board.screenOff) {
                app.saver.displayOff.run()
                host.end()
                return
            }
            showNotice()
            followSong(plan)
            showLyrics()

            if (ticks++ % HALF_MINUTE_TICKS == 0) {
                app.saver.stayAwake.poke()
                // Downloads run only while a screensaver is on the screen; the store itself spaces the retries.
                app.saver.clips.fetch { if (run === this) refreshClips() }
            }
            handler.removeCallbacks(beat)
            handler.postDelayed(beat, TICK_MS)
        }

        private fun fadeOut(on: Boolean) {
            if (on == ending) return
            ending = on
            curtainFade.to(if (on) 1f else 0f, if (on) END_FADE_MS else Fades.START_MS)
        }

        /** A day-part boundary crosses over 30 s, the cap with it (AC-7). */
        private fun updateLook(part: DayPart, now: Long) {
            val target = Looks.of(part, settings)
            val current = fromLook?.let { Looks.transition(it, toLook!!, now - lookSinceMs) }
            if (target != toLook) {
                fromLook = current ?: target
                toLook = target
                lookSinceMs = now
            }
            val look = Looks.transition(fromLook!!, toLook!!, now - lookSinceMs)
            cap = look.cap
            scene?.look(look)
            leaving?.first?.look(look)
        }

        private fun render(plan: ScenePlan, now: Long) {
            val track = music.track.takeIf { plan.scene == SceneId.MUSIC }
            val key = SceneKey(plan.scene, plan.fallback, track?.let { "${it.title}\n${it.artist}\n${it.hasArt}" })
            if (key != sceneKey) {
                val next = create(plan) ?: return
                next.look(Looks.transition(fromLook!!, toLook!!, now - lookSinceMs))
                dropLeaving()
                sceneLayer.addView(next.view, FrameLayout.LayoutParams(-1, -1))
                scene?.let { old ->
                    next.view.alpha = 0f
                    val fade = Fade(next.view)
                    leaving = old to fade
                    fade.to(1f, Fades.SCENE_MS) { dropLeaving() }
                }
                scene = next
                sceneKey = key
                sceneSinceMs = now
            }
            (scene as? MusicScene)?.paused(music.paused)

            val overPicture = plan.scene == SceneId.CONTEXT || plan.scene == SceneId.MUSIC || plan.scene == SceneId.RAIN ||
                (!plan.fallback && (plan.scene == SceneId.FIRE || plan.scene == SceneId.SOFT_LIGHT))
            val size = when {
                plan.clock == ClockSpot.CENTER -> 160
                plan.scene == SceneId.MUSIC -> 40
                else -> 52
            }
            clock.show(plan.clock, size, overPicture && plan.clock == ClockSpot.TOP_RIGHT, now, cap)

            val shownFor = now - sceneSinceMs
            val label = when {
                options.preview && now - startMs < PREVIEW_LABEL_MS -> previewLabel(plan)
                shownFor in REASON_AFTER_MS until REASON_AFTER_MS + settings.reasonSec * 1000L -> plan.reason
                else -> null
            }
            receipt.show(label, cap, Fades.SCENE_MS)
            showWeather(plan, now, overPicture)
        }

        private fun showWeather(plan: ScenePlan, now: Long, overPicture: Boolean) {
            val store = app.saver.weather
            val place = settings.weatherPlace
            val allowed = gate.allows(NetFeature.WEATHER)
            // The plain clock asks nothing of the network (AC-17).
            if (allowed && plan.scene != SceneId.PLAIN_CLOCK) store.refresh(place, now)
            val view = WeatherRules.view(place, store.cache, allowed, plan.scene, now)
            val label = view?.label { timeFormat.format(Date(it)) }
            weather.show(view, label, overPicture, clock.cornerWidth(), cap)
        }

        /** Asks for the lyrics of the song on the wall; the text of any other is forgotten (AC-21). */
        private fun followSong(plan: ScenePlan) {
            val track = music.track.takeIf { plan.scene == SceneId.MUSIC && gate.allows(NetFeature.LYRICS) }
            val next = track?.let(Song::of)
            if (next != song) {
                song = next
                songSinceMs = SystemClock.elapsedRealtime()
            }
            lyrics.want(next, SystemClock.elapsedRealtime())?.let(::fetchLyrics)
        }

        private fun showLyrics() {
            handler.removeCallbacks(lyricsBeat)
            val shown = scene as? MusicScene ?: return
            val now = SystemClock.elapsedRealtime()
            val position = music.track?.playhead?.takeIf { it.speed > 0 }?.at(now)
            // A card or the prompt lies over the lower part of the lyrics' place.
            val text = lyrics.text.takeUnless { music.paused || board.notice != null }
            val view = text?.let { LyricsPicker.view(it, position, position ?: (now - songSinceMs)) }
            shown.lyrics(view)
            // A second is too coarse for a line that follows the voice.
            if (view is LyricsView.Synced) handler.postDelayed(lyricsBeat, LINE_MS)
        }

        private fun fetchLyrics(wanted: Song) {
            val agent = app.saver.userAgent
            app.saver.web.execute {
                val answer = app.saver.gate.run(NetFeature.LYRICS) {
                    Web.get(
                        Lrclib.url(wanted).value,
                        LYRICS_CAP,
                        headers = mapOf("User-Agent" to agent),
                        timeoutMs = NetworkLimits.STALL_TIMEOUT_MS,
                        httpsOnly = true,
                    )
                }
                val text = answer?.text()?.let { Lrclib.parse(it, wanted) }
                handler.post {
                    if (run !== this) return@post
                    // 404: the service does not have this song.
                    if (answer != null && (answer.body != null || answer.status == 404)) {
                        lyrics.found(wanted, text)
                    } else {
                        lyrics.failed(wanted, SystemClock.elapsedRealtime(), answer?.retryAfterSec)
                    }
                }
            }
        }

        /** A preview of «Что смотрели» with nothing to show says what stands in for it. */
        private fun previewLabel(plan: ScenePlan): String {
            val missing = settings.pinned == SceneId.CONTEXT && plan.scene != SceneId.CONTEXT && plan.scene != SceneId.MUSIC
            if (!missing) return "Просмотр · любая кнопка — выйти"
            return "Недоступно, показан ${SaverPage.sceneName(plan.scene).lowercase()}"
        }

        private fun dropLeaving() {
            val (old, fade) = leaving ?: return
            leaving = null
            fade.cancel()
            scene?.view?.alpha = 1f
            sceneLayer.removeView(old.view)
            old.dispose()
        }

        /** Null when the scene failed: it is then left out of this run and the router answers again (AC-17). */
        private fun create(plan: ScenePlan): Scene? = try {
            when (plan.scene) {
                SceneId.PLAIN_CLOCK -> PlainScene(context)
                SceneId.RAIN -> rain(plan)
                SceneId.STARS -> SkyScene(context, ui.animate, seed, theme, floor) { failed(SceneId.STARS) }
                SceneId.CONTEXT -> picture()
                SceneId.MUSIC -> musicScene()
                SceneId.FIRE, SceneId.SOFT_LIGHT -> {
                    val file = app.saver.clips.file(plan.scene).takeUnless { plan.fallback }
                    if (file == null) {
                        GradientScene(context, ui.animate, seed)
                    } else {
                        ClipScene(context, ui.animate, seed, file) { clipBroken(plan.scene) }
                    }
                }
            }
        } catch (e: RuntimeException) {
            sceneError(plan.scene, e)
        } catch (e: OutOfMemoryError) {
            sceneError(plan.scene, e)
        }

        private fun sceneError(id: SceneId, e: Throwable): Scene? {
            Log.w(TAG, "scene $id failed: ${e.javaClass.simpleName}")
            failed(id)
            return null
        }

        private fun failed(id: SceneId) {
            if (run !== this) return
            // The plain clock is the last resort.
            if (id == SceneId.PLAIN_CLOCK) return host.end()
            broken += id
            again()
        }

        private fun again() {
            handler.removeCallbacks(beat)
            handler.post(beat)
        }

        private fun clipBroken(id: SceneId) {
            if (run !== this) return
            Log.w(TAG, "the clip of $id does not play")
            app.saver.clips.broken(id)
            refreshClips()
            again()
        }

        private fun picture(): Scene {
            val title = pick!!.title!!
            val file = app.shelf.store.backdrop(Backdrops.fileName(title.key))
            return PictureScene(context, ui.animate, seed, file, app.saver.worker) {
                if (run !== this) return@PictureScene
                // No picture: the mood scene of the hour, and the file is fetched again by the shelf.
                file.delete()
                pick = pick?.copy(title = null)
                again()
            }
        }

        private fun rain(plan: ScenePlan): Scene {
            val picture = pick?.title?.let { app.shelf.store.backdrop(Backdrops.fileName(it.key)) }
            return RainScene(context, ui.animate, seed, picture, { rainPhoto }, Looks.of(plan.part, settings)) {
                failed(SceneId.RAIN)
            }
        }

        private fun musicScene(): Scene {
            val track = music.track!!
            val art = playing?.takeIf { it.track.title == track.title }?.art
            val link = if (art != null) null else CoverArt.of(track, app.saver.gate.allows(NetFeature.COVER_LINKS)) as? CoverArt.Link
            val next = MusicScene(ui, ui.animate, seed, track, coverBlock = art != null || link != null)
            if (art != null) {
                next.cover(if (art.width > COVER_PX || art.height > COVER_PX) Bitmap.createScaledBitmap(art, COVER_PX, COVER_PX, true) else art)
                return next
            }
            if (link == null) return next
            app.saver.worker.execute {
                val bitmap = cover(link.url) ?: return@execute
                handler.post { if (run === this && scene === next) guard { next.reveal(bitmap) } }
            }
            return next
        }

        /** Null when there is no cover to show; running out of memory leaves the scene without one (AC-17). */
        private fun cover(url: String): Bitmap? = try {
            download(url)
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "the cover does not fit in memory")
            null
        }

        private fun download(url: String): Bitmap? {
            val bytes = app.saver.gate.run(NetFeature.COVER_LINKS) {
                Web.get(url, COVER_CAP, timeoutMs = NetworkLimits.STALL_TIMEOUT_MS)
            }?.body ?: return null
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            var sample = 1
            while (options.outWidth / sample > COVER_PX || options.outHeight / sample > COVER_PX) sample *= 2
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }

        private fun showNotice() {
            val next = board.notice
            if (next == notice) return
            notice = next
            noticeFade?.cancel()
            // At most one card is on its way out: an older one goes at once.
            while (noticeLayer.childCount > (if (noticeView == null) 0 else 1)) noticeLayer.removeViewAt(0)
            noticeView?.let { old -> Fade(old).to(0f, Fades.SCENE_MS) { noticeLayer.removeView(old) } }
            noticeView = next?.let { shown ->
                val icon = (shown as? Notice.Card)?.let { card -> appIcon(card) }
                noticeCard(ui, shown, cap, icon).also { card ->
                    card.alpha = 0f
                    noticeLayer.addView(card, ui.at(96, 834, 960, Ui.WRAP))
                    noticeFade = Fade(card).also { it.to(1f, Fades.SCENE_MS) }
                }
            }
        }

        /** Where only the app is known, the card that names it carries its icon as a small mark (AC-12). */
        private fun appIcon(card: Notice.Card) = pick?.takeIf { it.title == null && it.appName in card.card.title }
            ?.let { apps[it.packageName] }?.let(app.catalog::icon)
    }

    private data class SceneKey(val scene: SceneId, val fallback: Boolean, val track: String?)

    private companion object {
        const val TAG = "HaloTV"
        const val TICK_MS = 1_000L
        const val END_FADE_MS = 5_000L
        const val HALF_MINUTE_TICKS = 30
        const val REASON_AFTER_MS = 3_000L
        const val PREVIEW_LABEL_MS = 6_000L
        const val COVER_PX = 640
        const val COVER_CAP = 1024 * 1024
        const val LYRICS_CAP = 512 * 1024
        const val LINE_MS = 250L

        /** Keys that keep their system behaviour (AC-5). */
        val SYSTEM_KEYS = setOf(
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_SLEEP,
            KeyEvent.KEYCODE_WAKEUP,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_MUTE,
            KeyEvent.KEYCODE_TV_INPUT,
            KeyEvent.KEYCODE_SETTINGS,
            KeyEvent.KEYCODE_SEARCH,
            KeyEvent.KEYCODE_ASSIST,
            KeyEvent.KEYCODE_VOICE_ASSIST,
        )
    }
}
