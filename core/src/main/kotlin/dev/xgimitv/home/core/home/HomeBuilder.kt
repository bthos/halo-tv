package dev.xgimitv.home.core.home

import dev.xgimitv.home.core.config.Config
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.status.StatusChips
import dev.xgimitv.home.core.status.StatusInputs
import dev.xgimitv.home.core.system.LauncherIds
import dev.xgimitv.home.core.text.RuText
import dev.xgimitv.home.core.tip.TipContext
import dev.xgimitv.home.core.tip.TipEnv
import dev.xgimitv.home.core.tip.TipRouter

/** An HA tile as the owner configured it; [confirm] marks a risky action that needs a second OK (HA AC-6). */
data class HaTileSpec(
    val tileId: String,
    val label: String,
    val confirm: Boolean,
    val status: TileStatus,
    /** OK does something; a card may point only at such a tile. */
    val acts: Boolean = true,
)

/** A network feed as its cache stands: when it last succeeded, and why it may be behind. */
data class FeedState(val refreshedAtMs: Long? = null, val online: Boolean = true, val failing: Boolean = false)

/**
 * What the media shelf has to show, from its local cache only: Home never calls the network (UX-R6). [rtve] is null when
 * RTVE is switched off in config; [channelCount] is null while no playlist source is on.
 */
data class ShelfAvailability(
    val tokenSet: Boolean = false,
    val keyRejected: Boolean = false,
    val continueCount: Int = 0,
    val watchlistCount: Int = 0,
    val trending: FeedState = FeedState(),
    val rtve: FeedState? = FeedState(),
    val channelCount: Int? = null,
    val channelsStaleSinceMs: Long? = null,
)

/** Everything one Home build needs, gathered by the adapter from local data. [installed] maps package to label. */
data class HomeInputs(
    val config: Config,
    val installed: Map<String, String>,
    /** The [GrowingDock] places; read only while `config.dock` is empty. */
    val grownDock: List<String?> = emptyList(),
    val roomInputs: List<String> = emptyList(),
    val haTiles: List<HaTileSpec> = emptyList(),
    val shelf: ShelfAvailability = ShelfAvailability(),
    val ctx: TipContext,
    val status: StatusInputs = StatusInputs(),
    /** Views in the «Окно» preset; 0 leaves the tile out. */
    val windowViews: Int? = null,
)

/**
 * Builds [HomeModel] once, between wake and first frame (UX-R2, C3): deterministic, no I/O, complete from empty
 * inputs. Zone contents and positions come from `config.json`, the probe and the shelf, never from ranking (UX §4.2);
 * only the Tip is chosen by evidence.
 */
object HomeBuilder {
    const val MAX_HA_TILES = 8
    private const val STALE_AFTER_MS = 24L * 60 * 60 * 1000

    fun build(inputs: HomeInputs): HomeModel {
        val tiles = inputs.haTiles.take(MAX_HA_TILES)
        val home = HomeModel(
            tip = null,
            tipHidden = false,
            strip = StatusChips.build(inputs.status, inputs.ctx.nowMs).chips,
            room = room(inputs.roomInputs, tiles),
            content = content(inputs.shelf, inputs.windowViews, inputs.ctx),
            dock = emptyList(),
        )
        val docked = withDock(home, inputs.config, inputs.installed, inputs.grownDock)
        // The dock comes first: the first-step card speaks of it.
        val acting = tiles.filter { it.acts }.associate { it.tileId to it.label }
        val env = TipEnv(
            installed = inputs.installed,
            excluded = inputs.config.hidden + LauncherIds.PACKAGE,
            knownTileIds = acting.keys,
            tileNames = acting,
            dockHasRoom = docked.freeDockPlaces.isNotEmpty(),
        )
        return docked.copy(tip = TipRouter.route(inputs.ctx, env))
    }

    private fun room(roomInputs: List<String>, tiles: List<HaTileSpec>): List<HomeItem> {
        val inputs = roomInputs.mapNotNull { LaunchAction.parse("input:$it") as? LaunchAction.Input }
            .distinct()
            .map { InputItem("input:${it.name}", it.label, it.name) }
        val ha = tiles.map { HaTileItem("ha:${it.tileId}", it.label, it.tileId, it.confirm, it.status) }
        val items = inputs + ha
        return items.ifEmpty { listOf(InfoItem("info:room", "Комната не настроена")) }
    }

    /** The shelf zone in its fixed order (ux M-1): a tile is absent only when config switches its source off. */
    private fun content(shelf: ShelfAvailability, windowViews: Int?, ctx: TipContext): List<HomeItem> = listOfNotNull(
        ContentItem(
            id = "content:continue",
            label = "Продолжить",
            kind = ContentKind.CONTINUE,
            status = if (shelf.continueCount == 0) "ничего не открывали" else positions(shelf.continueCount),
            setup = false,
        ),
        ContentItem(
            id = "content:watchlist",
            label = "Мой список",
            kind = ContentKind.WATCHLIST,
            status = if (shelf.watchlistCount == 0) "список пуст" else positions(shelf.watchlistCount),
            setup = false,
        ),
        trending(shelf, ctx),
        shelf.rtve?.let { feed ->
            val (status, stale) = feedStatus(feed, ctx, fresh = "эфир и кино")
            ContentItem("content:rtve", "RTVE", ContentKind.RTVE, status, setup = false, stale = stale)
        },
        channels(shelf, ctx),
        window(windowViews),
    )

    private fun trending(shelf: ShelfAvailability, ctx: TipContext): ContentItem {
        // UX-R13: the setup tile stands in the feature's own place and moves nothing else.
        if (!shelf.tokenSet || shelf.keyRejected) {
            return ContentItem(
                id = "content:trending",
                label = if (shelf.tokenSet) "Ключ TMDB не принят" else "Нужен ключ TMDB",
                kind = ContentKind.TRENDING,
                status = if (shelf.tokenSet) "OK — заменить" else "OK — добавить с телефона",
                setup = true,
            )
        }
        val (status, stale) = feedStatus(shelf.trending, ctx, fresh = null)
        return ContentItem("content:trending", "Тренды", ContentKind.TRENDING, status, setup = false, stale = stale)
    }

    /** The status line of a network feed (ux §2) and whether it speaks of old data. A null [fresh] says when it was. */
    private fun feedStatus(feed: FeedState, ctx: TipContext, fresh: String?): Pair<String, Boolean> {
        val at = feed.refreshedAtMs
        val since = at?.let { " · от ${RuText.asOf(it, ctx.nowMs, ctx.zone)}" }.orEmpty()
        return when {
            !feed.online -> "нет сети$since" to true
            feed.failing -> "не отвечает$since" to true
            at == null -> "ещё не обновлялось" to false
            ctx.nowMs - at > STALE_AFTER_MS -> RuText.updatedAt(at, ctx.nowMs, ctx.zone) to true
            else -> (fresh ?: RuText.updatedAt(at, ctx.nowMs, ctx.zone)) to false
        }
    }

    /** Always present: with no source on it is the way to add one (AC-28). */
    private fun channels(shelf: ShelfAvailability, ctx: TipContext): ContentItem {
        val stale = shelf.channelCount?.let { shelf.channelsStaleSinceMs }
        val status = when {
            stale != null -> "список от ${RuText.asOf(stale, ctx.nowMs, ctx.zone)}"
            else -> shelf.channelCount?.let { RuText.count(it, "канал", "канала", "каналов") } ?: "добавить каналы"
        }
        return ContentItem("content:channels", "Телеканалы", ContentKind.CHANNELS, status, setup = false, stale = stale != null)
    }

    /** Needs no setup and no network: the list ships with the app. */
    private fun window(views: Int?): ContentItem? = if (views == null) {
        null
    } else {
        ContentItem("content:window", "Окно", ContentKind.WINDOW, RuText.count(views, "вид", "вида", "видов"), setup = false)
    }

    private fun positions(n: Int) = RuText.count(n, "позиция", "позиции", "позиций")

    /**
     * [model] with its dock drawn: the owner's `config.dock` if it lists anything, otherwise the grown places, the free
     * ones kept so that the two end-caps never move. Removing a tile redraws this zone alone.
     */
    fun withDock(model: HomeModel, config: Config, installed: Map<String, String>, grownDock: List<String?>): HomeModel {
        val places: List<String?> = if (config.dock.isNotEmpty()) {
            config.dock.distinct().filter { it in installed }
        } else {
            List(GrowingDock.SIZE) { i -> grownDock.getOrNull(i)?.takeIf { it in installed && it !in config.hidden } }
        }
        val apps = places.filterNotNull().map { AppItem("app:$it", config.renames[it] ?: installed.getValue(it), it) }
        return model.copy(
            dock = apps + listOf(
                EndcapItem("dock:apps", "Приложения", Endcap.APPS),
                EndcapItem("dock:settings", "Настройки", Endcap.SETTINGS),
            ),
            freeDockPlaces = places.indices.filterTo(HashSet()) { places[it] == null },
        )
    }
}
