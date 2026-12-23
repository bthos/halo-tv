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
data class HaTileSpec(val tileId: String, val label: String, val confirm: Boolean, val status: TileStatus)

/** What the media shelf has to show, from its local cache only: Home never calls the network (UX-R6). */
data class ShelfAvailability(
    val tokenSet: Boolean = false,
    val continueCount: Int = 0,
    val watchlistCount: Int = 0,
    val trendingRefreshedAtMs: Long? = null,
    val channelCount: Int? = null,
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
)

/**
 * Builds [HomeModel] once, between wake and first frame (UX-R2, C3): deterministic, no I/O, complete from empty
 * inputs. Zone contents and positions come from `config.json`, the probe and the shelf, never from ranking (UX §4.2);
 * only the Tip is chosen by evidence.
 */
object HomeBuilder {
    const val MAX_HA_TILES = 8

    fun build(inputs: HomeInputs): HomeModel {
        val tiles = inputs.haTiles.take(MAX_HA_TILES)
        val home = HomeModel(
            tip = null,
            tipHidden = false,
            strip = StatusChips.build(inputs.status, inputs.ctx.nowMs).chips,
            room = room(inputs.roomInputs, tiles),
            content = content(inputs.shelf, inputs.ctx),
            dock = emptyList(),
        )
        val docked = withDock(home, inputs.config, inputs.installed, inputs.grownDock)
        // The dock comes first: the first-step card speaks of it.
        val env = TipEnv(
            installed = inputs.installed,
            excluded = inputs.config.hidden + LauncherIds.PACKAGE,
            knownTileIds = tiles.map { it.tileId }.toSet(),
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

    private fun content(shelf: ShelfAvailability, ctx: TipContext): List<HomeItem> {
        val items = mutableListOf<HomeItem>(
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
            if (shelf.tokenSet) {
                ContentItem(
                    id = "content:trending",
                    label = "Тренды",
                    kind = ContentKind.TRENDING,
                    status = shelf.trendingRefreshedAtMs?.let { RuText.updatedAt(it, ctx.nowMs, ctx.zone) } ?: "ещё не обновлялось",
                    setup = false,
                )
            } else {
                // UX-R13: the setup tile stands in the feature's own place and moves nothing else.
                ContentItem(
                    id = "content:trending",
                    label = "Нужен ключ TMDB",
                    kind = ContentKind.TRENDING,
                    status = "добавьте ключ в config.json",
                    setup = true,
                )
            },
        )
        shelf.channelCount?.let { n ->
            items += ContentItem(
                id = "content:channels",
                label = "Телеканалы",
                kind = ContentKind.CHANNELS,
                status = RuText.count(n, "канал", "канала", "каналов"),
                setup = false,
            )
        }
        return items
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
