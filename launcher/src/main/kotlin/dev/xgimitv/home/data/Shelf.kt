package dev.xgimitv.home.data

import android.os.Handler
import android.os.Looper
import dev.xgimitv.home.core.config.ShelfConfig
import dev.xgimitv.home.core.home.FeedState
import dev.xgimitv.home.core.home.ShelfAvailability
import dev.xgimitv.home.core.playlist.Channel
import dev.xgimitv.home.core.playlist.ChannelGroups
import dev.xgimitv.home.core.playlist.M3uParser
import dev.xgimitv.home.core.playlist.PlaylistSource
import dev.xgimitv.home.core.playlist.SourceEffect
import dev.xgimitv.home.core.playlist.SourceEvent
import dev.xgimitv.home.core.playlist.SourceRules
import dev.xgimitv.home.core.playlist.SourceState
import dev.xgimitv.home.core.rtve.LiveChannel
import dev.xgimitv.home.core.rtve.Programme
import dev.xgimitv.home.core.rtve.RtveLinks
import dev.xgimitv.home.core.rtve.RtveParser
import dev.xgimitv.home.core.rtve.RtveRoutes
import dev.xgimitv.home.core.rtve.RtveRows
import dev.xgimitv.home.core.rtve.SearchPage
import dev.xgimitv.home.core.setup.CheckResult
import dev.xgimitv.home.core.setup.PlaylistCheck
import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.shelf.ApiRequest
import dev.xgimitv.home.core.shelf.Backdrops
import dev.xgimitv.home.core.shelf.FetchTickets
import dev.xgimitv.home.core.shelf.FeedKind
import dev.xgimitv.home.core.shelf.RefreshPolicy
import dev.xgimitv.home.core.shelf.SavedTitle
import dev.xgimitv.home.core.shelf.SavedTitles
import dev.xgimitv.home.core.shelf.ShelfRow
import dev.xgimitv.home.core.shelf.ShelfRows
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.Situation
import dev.xgimitv.home.core.shelf.TitleKind
import dev.xgimitv.home.core.shelf.TitleSource
import dev.xgimitv.home.core.shelf.TmdbKey
import dev.xgimitv.home.core.shelf.TmdbParser
import dev.xgimitv.home.core.shelf.TmdbRequests
import dev.xgimitv.home.core.shelf.WatchProvider
import dev.xgimitv.home.core.tip.Leaving
import dev.xgimitv.home.core.tip.ShelfFacts
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors

/** What a TMDB card adds once fetched. */
class TitleDetails(val trailerKey: String?, val providers: List<WatchProvider>)

/** A playlist that was fetched and counted; [staged] is the file to put in place when it can be saved. */
class CheckedPlaylist(val result: CheckResult, val channels: Int, val staged: File?)

/**
 * The media shelf's adapter: cache in [store], fetches on background threads, parsing in `:core`. Every public call is
 * made on the main thread and every callback comes back on it. Home reads only counts, flags and the small now/next
 * file, and never fetches (AC-1).
 */
class Shelf(val store: ShelfStore, private val network: Network) {
    private val main = Handler(Looper.getMainLooper())

    /** One refresh at a time. */
    private val refresher = Executors.newSingleThreadExecutor()

    /** What the user is waiting for: a key check, a search, a card, a source being turned on. */
    private val actions = Executors.newFixedThreadPool(2)

    private val inFlight = HashSet<FeedKind>()

    /** Called after a feed or a source changed. */
    var onChange: ((FeedKind) -> Unit)? = null

    /** The shelf block of the pushed `config.json`, set at each settle. */
    var pushed = ShelfConfig()

    val config: ShelfConfig get() = ShelfConfig.merge(pushed, store.privateConfig())

    fun online(): Boolean = network.online()

    private fun keyRejected(config: ShelfConfig): Boolean =
        config.token?.let { store.rejectedKey == digest(it) } == true

    private fun digest(key: Secret): String = MessageDigest.getInstance("SHA-256")
        .digest(key.value.toByteArray()).joinToString("") { "%02x".format(it) }

    // ---- Home ----

    fun availability(): ShelfAvailability {
        val config = config
        val online = online()
        val sources = store.enabledSources
        return ShelfAvailability(
            tokenSet = config.token != null,
            keyRejected = keyRejected(config),
            continueCount = store.continued.size,
            watchlistCount = store.watchlist.size,
            trending = FeedState(store.refreshedAt(TMDB), online, store.error(TMDB) != null),
            rtve = if (!config.rtveEnabled) {
                null
            } else {
                FeedState(store.refreshedAt(LIVES), online, store.error(LIVES) != null || store.error(CATALOGUE) != null)
            },
            channelCount = if (sources.isEmpty()) null else sources.sumOf(store::channelCount),
            channelsStaleSinceMs = sources.filter { store.error(sourceFeed(it)) != null }
                .mapNotNull { store.refreshedAt(sourceFeed(it)) }.minOrNull(),
        )
    }

    /** What the Tip may use: only the user's own actions, and RTVE facts that are still current (AC-30). */
    fun facts(justClosedKey: String?, nowMs: Long): ShelfFacts {
        val config = config
        if (!config.rtveEnabled) return ShelfFacts()
        val launches = store.channelLaunches
        val playing = HashMap<String, Programme>()
        if (launches.isNotEmpty()) {
            for (channel in lives()) {
                val on = listOfNotNull(channel.now, channel.next).firstOrNull { nowMs >= it.startMs && nowMs < it.endMs }
                if (on != null) playing[channel.idAsset] = on
            }
        }
        val catalogueAt = store.refreshedAt(CATALOGUE)
        val watchlist = store.watchlist
        val expiring = if (catalogueAt != null && nowMs - catalogueAt < DAY_MS) store.expiringKeys else emptySet()
        return ShelfFacts(
            channelLaunches = launches,
            nowPlaying = playing,
            leaving = Leaving.of(watchlist, watchlist.map { it.title }.filter { it.key in expiring }),
            lastTitle = store.continued.firstOrNull {
                it.openedWith == RtveLinks.PACKAGE && it.title.source == TitleSource.RTVE
            },
            justClosedKey = justClosedKey,
            backCounts = store.backCounts,
        )
    }

    /** TMDB data is not kept past six months, on the user's entries or in the cache. */
    fun purge(nowMs: Long) {
        store.watchlist.let { list -> SavedTitles.purge(list, nowMs).let { if (it != list) store.watchlist = it } }
        store.continued.let { list -> SavedTitles.purge(list, nowMs).let { if (it != list) store.continued = it } }
        val fetchedAt = store.refreshedAt(TMDB) ?: return
        if (nowMs - fetchedAt > SavedTitles.TMDB_KEEP_MS) {
            store.delete(TRENDS_FILE)
            store.forget(TMDB)
        }
    }

    // ---- cache ----

    fun trends(): List<ShelfRow> = ShelfRows.decode(store.read(TRENDS_FILE) ?: "[]")

    fun catalogue(): List<ShelfRow> = ShelfRows.decode(store.read(CATALOGUE_FILE) ?: "[]")

    /** The cached channels, or before anything was fetched the configured names, which still open. */
    fun lives(): List<LiveChannel> {
        val wanted = config.rtveChannels
        val cached = store.read(LIVES_FILE)?.let { RtveParser.lives(it, wanted) }
        return cached ?: wanted.mapNotNull { abbr ->
            KNOWN_CHANNELS[abbr]?.let { (name, id) -> LiveChannel(abbr, name, null, id, null, null) }
        }
    }

    /** The failing route of RTVE, for the debug line (AC-22). */
    fun rtveError(): String? = store.error(LIVES) ?: store.error(CATALOGUE)

    // ---- refresh ----

    /** The user asked to try again: the last attempt no longer holds the next one back. */
    fun retry(kind: FeedKind) = store.forgetAttempt(feed(kind))

    /** The network is back: what failed may be tried at once, whatever the interval says. */
    fun retryFailed() {
        failedBackdrops.clear()
        for (kind in listOf(FeedKind.TMDB, FeedKind.NOW_NEXT, FeedKind.CATALOGUE)) {
            if (store.error(feed(kind)) != null) retry(kind)
        }
        if (store.enabledSources.any { store.error(sourceFeed(it)) != null }) retry(FeedKind.PLAYLIST)
    }

    fun refreshing(kind: FeedKind): Boolean = kind in inFlight

    fun refreshDue(situation: Situation) {
        for (kind in FeedKind.entries) refresh(kind, situation)
    }

    fun refresh(kind: FeedKind, situation: Situation, opened: Boolean = false) {
        val config = config
        // Another key than the rejected one (a new config.json) is tried at once.
        if (kind == FeedKind.TMDB && store.rejectedKey != null && !keyRejected(config)) {
            store.rejectedKey = null
            store.forgetAttempt(TMDB)
        }
        val wanted = when (kind) {
            FeedKind.TMDB -> config.token != null && !keyRejected(config)
            FeedKind.NOW_NEXT, FeedKind.CATALOGUE -> config.rtveEnabled
            FeedKind.PLAYLIST -> store.enabledSources.isNotEmpty()
        }
        if (!wanted || kind in inFlight || !online()) return
        val now = System.currentTimeMillis()
        if (!RefreshPolicy.due(kind, store.attemptedAt(feed(kind)), now, situation, opened)) return
        inFlight += kind
        store.attempted(feed(kind), now)
        when (kind) {
            FeedKind.TMDB -> refreshTmdb(config)
            FeedKind.NOW_NEXT -> refreshLives(config)
            FeedKind.CATALOGUE -> refreshCatalogue(config)
            FeedKind.PLAYLIST -> refreshPlaylists(config)
        }
    }

    /** Runs [work] off the main thread and its result on it. */
    private fun <T> run(kind: FeedKind, work: () -> T, done: (T) -> Unit) {
        refresher.execute {
            val result = work()
            main.post {
                inFlight -= kind
                done(result)
                onChange?.invoke(kind)
            }
        }
    }

    private fun tmdb(request: ApiRequest): Fetched = Web.get(request.url, TMDB_CAP, request.headers)

    private fun refreshTmdb(config: ShelfConfig) {
        val key = config.token ?: return
        val outdated = (store.watchlist + store.continued)
            .filter { it.title.source == TitleSource.TMDB && needsMetadata(it) }
            .map { it.title }.distinctBy { it.key }.take(MAX_DETAILS)
        class Result(val rows: List<ShelfRow>?, val rejected: Boolean, val titles: List<ShelfTitle>)
        run(FeedKind.TMDB, {
            val requests = listOf(
                Triple("Сейчас в тренде", TmdbRequests.trending(key, config.language), null),
                Triple("Популярные фильмы", TmdbRequests.popular(key, TitleKind.FILM, config.language), TitleKind.FILM),
                Triple("Популярные сериалы", TmdbRequests.popular(key, TitleKind.SERIES, config.language), TitleKind.SERIES),
            )
            var rejected = false
            val rows = ArrayList<ShelfRow>()
            for ((label, request, kind) in requests) {
                val fetched = tmdb(request)
                if (fetched.status == 401) rejected = true
                val titles = fetched.text()?.let { TmdbParser.titles(it, kind) } ?: break
                rows += ShelfRow(label, titles)
            }
            val complete = rows.takeIf { it.size == requests.size }
            if (complete != null) store.write(TRENDS_FILE, ShelfRows.encode(complete).toByteArray())
            val titles = if (complete == null) {
                emptyList()
            } else {
                outdated.mapNotNull { title ->
                    tmdb(TmdbRequests.details(key, title, config.language)).text()?.let { TmdbParser.title(it, title.kind) }
                }
            }
            Result(complete, rejected, titles)
        }) { result ->
            val now = System.currentTimeMillis()
            if (result.rejected) store.rejectedKey = digest(key)
            if (result.rows != null) {
                store.rejectedKey = null
                store.succeeded(TMDB, now)
                updateMetadata(result.titles, now)
            } else {
                store.failed(TMDB, "api.themoviedb.org")
            }
        }
    }

    private fun needsMetadata(saved: SavedTitle): Boolean =
        saved.title.name.isEmpty() || System.currentTimeMillis() - saved.fetchedAtMs > REFETCH_AFTER_MS

    private fun updateMetadata(titles: List<ShelfTitle>, nowMs: Long) {
        if (titles.isEmpty()) return
        val byKey = titles.associateBy { it.key }
        fun update(list: List<SavedTitle>) = list.map { saved ->
            byKey[saved.title.key]?.let { saved.copy(title = it, fetchedAtMs = nowMs) } ?: saved
        }
        store.watchlist = update(store.watchlist)
        store.continued = update(store.continued)
        syncBackdrops()
    }

    // ---- backdrops ----

    private val fetchingBackdrops = HashSet<String>()

    /** Not tried again until the network comes back or the process starts anew. */
    private val failedBackdrops = HashSet<String>()

    /**
     * The screensaver's pictures of what is in «Продолжить» (AC-12): what no longer belongs goes at once, what is
     * missing is fetched. This is shelf traffic, made while the shelf is in use; the screensaver only reads.
     */
    fun syncBackdrops() {
        val plan = Backdrops.plan(store.continued, store.backdropNames(), System.currentTimeMillis())
        plan.delete.forEach { store.backdrop(it).delete() }
        if (!online()) return
        for (saved in plan.fetch) {
            val url = saved.title.backdropUrl ?: continue
            val name = Backdrops.fileName(saved.title.key)
            if (name in failedBackdrops || !fetchingBackdrops.add(name)) continue
            act({ Web.get(url, BACKDROP_CAP).body?.let { store.stageBackdrop(name, it) } }) { staged ->
                fetchingBackdrops -= name
                if (staged == null) {
                    failedBackdrops += name
                    return@act
                }
                // The title may have left the list while its picture was on the way.
                val wanted = Backdrops.plan(store.continued, emptySet(), System.currentTimeMillis()).fetch
                if (wanted.any { Backdrops.fileName(it.title.key) == name }) store.commitBackdrop(staged, name) else staged.delete()
            }
        }
    }

    /** `route · what happened`, without the query. */
    private fun failure(url: String, fetched: Fetched): String {
        val what = when {
            fetched.status == null -> "нет ответа"
            fetched.status != 200 -> "HTTP ${fetched.status}"
            else -> "формат"
        }
        return "${RtveRoutes.debugName(url)} · $what"
    }

    private fun refreshLives(config: ShelfConfig) {
        run(FeedKind.NOW_NEXT, {
            val fetched = Web.get(RtveRoutes.LIVES, RTVE_CAP)
            val body = fetched.body
            if (body != null && RtveParser.lives(body.toString(Charsets.UTF_8), config.rtveChannels) != null) {
                store.write(LIVES_FILE, body)
                null
            } else {
                failure(RtveRoutes.LIVES, fetched)
            }
        }) { error ->
            if (error == null) store.succeeded(LIVES, System.currentTimeMillis()) else store.failed(LIVES, error)
        }
    }

    private fun refreshCatalogue(config: ShelfConfig) {
        class Result(val error: String?, val rows: List<ShelfRow>?)
        run(FeedKind.CATALOGUE, {
            val home = Web.get(RtveRoutes.HOME, RTVE_CAP)
            val rows = home.text()?.let(RtveParser::home)
            if (rows == null) {
                Result(failure(RtveRoutes.HOME, home), null)
            } else {
                val before = catalogue().associateBy { it.label }
                var error: String? = null
                val next = RtveRows.pick(rows, config.rtveRows).mapNotNull { pick ->
                    var complete = true
                    val titles = pick.urls.flatMap { url ->
                        val fetched = Web.get(url, RTVE_CAP)
                        val titles = fetched.text()?.let { RtveParser.collection(it, pick.expiring) }
                        if (titles == null) {
                            complete = false
                            error = failure(url, fetched)
                        }
                        titles.orEmpty()
                    }.distinctBy { it.key }.take(MAX_ROW)
                    // A collection that failed leaves the row as it was.
                    val old = before[pick.label]
                    when {
                        !complete && old != null -> old
                        titles.isEmpty() -> null
                        else -> ShelfRow(pick.label, titles, pick.expiring)
                    }
                }
                val keep = next.takeIf { it.isNotEmpty() || error == null }
                if (keep != null) store.write(CATALOGUE_FILE, ShelfRows.encode(keep).toByteArray())
                Result(error, keep)
            }
        }) { result ->
            val rows = result.rows
            if (rows != null) {
                store.expiringKeys = rows.filter { it.expiring }.flatMap { row -> row.titles.map { it.key } }.toSet()
            }
            if (result.error == null) store.succeeded(CATALOGUE, System.currentTimeMillis()) else store.failed(CATALOGUE, result.error)
        }
    }

    private fun refreshPlaylists(config: ShelfConfig) {
        class Wanted(val source: PlaylistSource, val address: String, val ticket: Int)
        val own = config.playlist?.value
        val sources = store.enabledSources.mapNotNull { source ->
            (source.address ?: own)?.let { Wanted(source, it, tickets.current(source)) }
        }
        run(FeedKind.PLAYLIST, {
            sources.map { it to fetchPlaylist(it.source, Web.get(it.address, PLAYLIST_CAP, truncate = true)) }
        }) { results ->
            val now = System.currentTimeMillis()
            for ((wanted, result) in results) {
                val source = wanted.source
                when {
                    // Switched off, or given a newer list, while it was being fetched.
                    !tickets.isCurrent(source, wanted.ticket) || source !in store.enabledSources -> result.staged?.delete()
                    result.staged != null -> keepSource(source, result.staged, result.count ?: 0, now)
                    else -> store.failed(sourceFeed(source), "плейлист")
                }
            }
        }
    }

    /** A fetched playlist: [count] is null without an answer; [staged] is there only when it has channels. */
    private class FetchedPlaylist(val count: Int?, val staged: File?)

    /** Off the main thread: parses what came and writes it beside the source's file. */
    private fun fetchPlaylist(source: PlaylistSource, fetched: Fetched): FetchedPlaylist {
        val body = fetched.body ?: return FetchedPlaylist(null, null)
        val count = count(body)
        return FetchedPlaylist(count, if (count > 0) store.stage(sourceFile(source), body) else null)
    }

    // ---- what the user asked for ----

    private fun <T> act(work: () -> T, done: (T) -> Unit) {
        actions.execute {
            val result = work()
            main.post { done(result) }
        }
    }

    /** Null when RTVE did not answer or answered something else. */
    fun search(query: String, page: Int, done: (SearchPage?) -> Unit) {
        val url = RtveRoutes.search(query, page) ?: return done(null)
        act({ Web.get(url, RTVE_CAP).text()?.let(RtveParser::search) }, done)
    }

    fun details(title: ShelfTitle, installed: Set<String>, done: (TitleDetails) -> Unit) {
        val config = config
        val key = config.token ?: return
        val providers = ShelfConfig.DEFAULT_PROVIDERS + config.providers
        act({
            val videos = tmdb(TmdbRequests.videos(key, title, config.language)).text()
            val where = tmdb(TmdbRequests.providers(key, title)).text()
            TitleDetails(
                videos?.let(TmdbParser::trailerKey),
                where?.let { TmdbParser.providers(it, config.region, providers, installed) }.orEmpty(),
            )
        }, done)
    }

    fun checkKey(value: Secret, done: (CheckResult) -> Unit) {
        val key = TmdbKey.normalize(value.value) ?: return done(CheckResult.REJECTED)
        act({ TmdbKey.result(tmdb(TmdbRequests.authCheck(key)).status) }, done)
    }

    /** Call only for an accepted key. */
    fun saveKey(value: Secret) {
        val key = TmdbKey.normalize(value.value) ?: return
        store.saveSecrets(token = key)
        store.rejectedKey = null
        store.forget(TMDB)
    }

    fun checkPlaylist(value: Secret, done: (CheckedPlaylist) -> Unit) {
        val address = PlaylistCheck.address(value.value) ?: return done(CheckedPlaylist(CheckResult.REJECTED, 0, null))
        act({
            val fetched = Web.get(address, PLAYLIST_CAP, truncate = true)
            val playlist = fetchPlaylist(PlaylistSource.OWN, fetched)
            // No answer or a server error leaves it unchecked; a "not found" is an answer without a list.
            val count = playlist.count ?: 0.takeIf { fetched.status != null && fetched.status < 500 }
            CheckedPlaylist(PlaylistCheck.result(count), count ?: 0, playlist.staged)
        }, done)
    }

    /** Call only for an accepted address: saves it and turns «Свой адрес» on. */
    fun saveOwnPlaylist(address: Secret, checked: CheckedPlaylist) {
        val staged = checked.staged ?: return
        store.saveSecrets(playlist = Secret(address.value.trim()))
        tickets.supersede(PlaylistSource.OWN)
        states.remove(PlaylistSource.OWN)
        store.enabledSources = store.enabledSources + PlaylistSource.OWN
        keepSource(PlaylistSource.OWN, staged, checked.channels, System.currentTimeMillis())
        onChange?.invoke(FeedKind.PLAYLIST)
    }

    private fun count(body: ByteArray): Int = M3uParser.parse(body.inputStream().bufferedReader().lineSequence()).size

    private fun keepSource(source: PlaylistSource, staged: File, count: Int, nowMs: Long) {
        store.commit(staged, sourceFile(source))
        store.setChannelCount(source, count)
        store.succeeded(sourceFeed(source), nowMs)
    }

    // ---- playlist sources ----

    /** Rows that are not on: loading, failed, just removed. What is on is read from [store]. */
    private val states = HashMap<PlaylistSource, SourceState>()

    /** A fetch that was cancelled or overtaken holds an old ticket. */
    private val tickets = FetchTickets<PlaylistSource>()

    fun sourceState(source: PlaylistSource): SourceState =
        if (source in store.enabledSources) {
            SourceState.On(
                store.channelCount(source),
                store.refreshedAt(sourceFeed(source)) ?: 0,
                store.error(sourceFeed(source)) != null,
            )
        } else {
            states[source] ?: SourceState.Off()
        }

    fun sourceEvent(source: PlaylistSource, event: SourceEvent) {
        val (next, effect) = SourceRules.reduce(sourceState(source), event)
        if (next !is SourceState.On) states[source] = next
        when (effect) {
            SourceEffect.FETCH -> fetchSource(source)
            SourceEffect.CANCEL -> tickets.supersede(source)
            SourceEffect.DROP_CHANNELS -> {
                tickets.supersede(source)
                store.enabledSources = store.enabledSources - source
                store.delete(sourceFile(source))
                store.setChannelCount(source, 0)
                store.forget(sourceFeed(source))
            }
            null -> Unit
        }
    }

    private fun fetchSource(source: PlaylistSource) {
        val address = source.address ?: config.playlist?.value ?: return
        val ticket = tickets.supersede(source)
        act({
            fetchPlaylist(source, Web.get(address, PLAYLIST_CAP, truncate = true, cancelled = { !tickets.isCurrent(source, ticket) }))
        }) { result ->
            if (!tickets.isCurrent(source, ticket)) {
                result.staged?.delete()
                return@act
            }
            val now = System.currentTimeMillis()
            val (next, _) = SourceRules.reduce(SourceState.Loading, SourceEvent.Loaded(result.count, now, !online()))
            if (next is SourceState.On && result.staged != null) {
                states.remove(source)
                store.enabledSources = store.enabledSources + source
                keepSource(source, result.staged, next.channels, now)
            } else {
                states[source] = if (next is SourceState.On) SourceState.Failed(offline = false) else next
            }
            onChange?.invoke(FeedKind.PLAYLIST)
        }
    }

    /** The last list read and the files it came from: a return to Телеканалы then draws it on its first frame. */
    private var channelCache: Pair<List<Triple<String, Long, Long>>, List<Pair<String, List<Channel>>>>? = null

    /** The channels of every source that is on, by group; read from the cached files, at once if they are unchanged. */
    fun channels(done: (List<Pair<String, List<Channel>>>) -> Unit) {
        val files = store.enabledSources.sorted().map { store.file(sourceFile(it)) }
        val stamp = files.map { Triple(it.name, it.lastModified(), it.length()) }
        channelCache?.let { (of, groups) -> if (of == stamp) return done(groups) }
        act({
            ChannelGroups.group(
                files.map { file ->
                    try {
                        if (file.isFile) file.useLines { M3uParser.parse(it) } else emptyList()
                    } catch (e: IOException) {
                        emptyList()
                    }
                },
            )
        }) { groups ->
            // An empty answer may be a failed read: ask the files again next time.
            if (groups.isNotEmpty()) channelCache = stamp to groups
            done(groups)
        }
    }

    private fun feed(kind: FeedKind): String = when (kind) {
        FeedKind.TMDB -> TMDB
        FeedKind.NOW_NEXT -> LIVES
        FeedKind.CATALOGUE -> CATALOGUE
        FeedKind.PLAYLIST -> "playlist"
    }

    private fun sourceFeed(source: PlaylistSource) = "source.${source.id}"

    private fun sourceFile(source: PlaylistSource) = "source_${source.id}.m3u"

    private companion object {
        const val TMDB = "tmdb"
        const val LIVES = "lives"
        const val CATALOGUE = "catalogue"
        const val TRENDS_FILE = "trends.json"
        const val LIVES_FILE = "lives.json"
        const val CATALOGUE_FILE = "catalogue.json"
        const val TMDB_CAP = 512 * 1024
        const val BACKDROP_CAP = 2 * 1024 * 1024
        const val RTVE_CAP = 1024 * 1024
        const val PLAYLIST_CAP = 5 * 1024 * 1024
        const val MAX_ROW = 20
        const val MAX_DETAILS = 10
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val REFETCH_AFTER_MS = 150 * DAY_MS

        /** `schedAbbr` to name and `idAsset`, as recorded on 2026-12-23: what opens before the first answer. */
        val KNOWN_CHANNELS = mapOf(
            "tv1" to ("La 1" to "1688877"),
            "la2" to ("La 2" to "1688885"),
            "24h" to ("24 Horas" to "1694255"),
            "dep" to ("Teledeporte" to "1712295"),
            "clan" to ("Clan" to "5466990"),
        )
    }
}
