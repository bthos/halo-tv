package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.home.HaTileSpec
import dev.xgimitv.home.core.home.HomeBuilder
import dev.xgimitv.home.core.home.TileState
import dev.xgimitv.home.core.home.TileStatus
import dev.xgimitv.home.core.text.RuText
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** A tile the owner chose; its id on Home is the entity id (D-5). */
data class HaTile(val entityId: String, val name: String)

/** An entity the picker can offer. */
data class HaEntity(
    val entityId: String,
    val name: String,
    val area: String?,
    val state: String,
    val unit: String?,
    val deviceClass: String?,
)

/** What a tile says about an entity. */
data class EntityState(val state: String, val unit: String?, val deviceClass: String?)

/** A diff of one entity: what is null is unchanged, [dropped] names the attributes that are gone. */
data class EntityChange(val state: String?, val unit: String?, val deviceClass: String?, val dropped: List<String>)

/** One `subscribe_entities` event. [asked] is set on the first, the snapshot: what it does not hold does not exist. */
data class EntityUpdate(
    val asked: List<String>?,
    val added: Map<String, EntityState>,
    val changed: Map<String, EntityChange>,
    val removed: List<String>,
) {
    internal companion object {
        fun parse(event: JsonObject, asked: List<String>?): EntityUpdate {
            val added = (event["a"] as? JsonObject).orEmpty().mapValues { (_, value) ->
                val entity = value as? JsonObject
                val attributes = entity?.get("a") as? JsonObject
                EntityState(
                    HaProtocol.string(entity, "s").orEmpty(),
                    HaProtocol.string(attributes, UNIT),
                    HaProtocol.string(attributes, DEVICE_CLASS),
                )
            }
            val changed = (event["c"] as? JsonObject).orEmpty().mapValues { (_, value) ->
                val plus = (value as? JsonObject)?.get("+") as? JsonObject
                val attributes = plus?.get("a") as? JsonObject
                val minus = (value as? JsonObject)?.get("-") as? JsonObject
                EntityChange(
                    HaProtocol.string(plus, "s"),
                    HaProtocol.string(attributes, UNIT),
                    HaProtocol.string(attributes, DEVICE_CLASS),
                    strings(minus?.get("a")),
                )
            }
            return EntityUpdate(asked, added, changed, strings(event["r"]))
        }

        private fun strings(element: JsonElement?): List<String> =
            (element as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
    }
}

private const val UNIT = "unit_of_measurement"
private const val DEVICE_CLASS = "device_class"

private fun parseJson(text: String?): JsonElement? = if (text == null) {
    null
} else {
    try {
        Json.parseToJsonElement(text)
    } catch (e: SerializationException) {
        null
    }
}

object HaTiles {
    fun encode(tiles: List<HaTile>): String = buildJsonArray {
        for (tile in tiles.take(HomeBuilder.MAX_HA_TILES)) {
            addJsonArray {
                add(tile.entityId)
                add(tile.name)
            }
        }
    }.toString()

    /** The owner's order, at most eight; unreadable: none. */
    fun decode(text: String?): List<HaTile> = (parseJson(text) as? JsonArray).orEmpty()
        .mapNotNull { row ->
            val pair = row as? JsonArray ?: return@mapNotNull null
            val id = (pair.getOrNull(0) as? JsonPrimitive)?.content ?: return@mapNotNull null
            val name = (pair.getOrNull(1) as? JsonPrimitive)?.content ?: return@mapNotNull null
            HaTile(id, name)
        }
        .distinctBy { it.entityId }
        .take(HomeBuilder.MAX_HA_TILES)

    /** [nowMs] is wall-clock time, like the board's. */
    fun specs(tiles: List<HaTile>, board: TileBoard, nowMs: Long): List<HaTileSpec> =
        tiles.map { HaTileSpec(it.entityId, it.name, confirm = false, status = board.status(it.entityId, nowMs)) }
}

/**
 * The last known states of the tiles. Its times are wall-clock: the board is stored, and an age has to hold across a
 * process death. Not thread-safe: one thread owns it.
 */
class TileBoard private constructor(
    /** A null value: the entity does not exist. */
    private val entries: HashMap<String, EntityState?>,
    /** When the channel was last known to be open. */
    private var liveMs: Long?,
    private var lostMs: Long?,
) {
    fun apply(update: EntityUpdate, nowMs: Long) {
        if (update.asked != null) {
            entries.clear()
            for (id in update.asked) entries[id] = update.added[id]
        } else {
            entries.putAll(update.added)
        }
        for ((id, change) in update.changed) {
            val old = entries[id] ?: continue
            entries[id] = EntityState(
                change.state ?: old.state,
                change.unit ?: old.unit.takeUnless { UNIT in change.dropped },
                change.deviceClass ?: old.deviceClass.takeUnless { DEVICE_CLASS in change.dropped },
            )
        }
        for (id in update.removed) entries[id] = null
        lostMs = null
        liveMs = nowMs
    }

    /** The open channel said something. True when the time to store has moved. */
    fun alive(nowMs: Long): Boolean {
        val last = liveMs
        if (lostMs != null || last == null || nowMs - last < ALIVE_STEP_MS) return false
        liveMs = nowMs
        return true
    }

    /** The socket is gone or closed; only the first call after a value counts. */
    fun lost(nowMs: Long) {
        if (lostMs == null) lostMs = nowMs
    }

    fun status(entityId: String, nowMs: Long): TileStatus {
        val entity = entries[entityId]
        val lost = lostMs
        return when {
            entityId !in entries -> stale("нет связи")
            lost != null -> stale(RuText.staleSince(nowMs - lost))
            entity == null -> stale("не найдено")
            entity.state == "unavailable" || entity.state == "unknown" -> stale("недоступно")
            entityId.startsWith("binary_sensor.") -> binary(entity)
            else -> TileStatus(TileState.OFF, value(entity))
        }
    }

    fun encode(): String = buildJsonObject {
        liveMs?.let { put("live", it) }
        lostMs?.let { put("lost", it) }
        putJsonObject("e") {
            for ((id, entity) in entries) {
                if (entity == null) {
                    put(id, JsonPrimitive(null as String?))
                } else {
                    putJsonObject(id) {
                        put("s", entity.state)
                        entity.unit?.let { put("u", it) }
                        entity.deviceClass?.let { put("c", it) }
                    }
                }
            }
        }
    }.toString()

    private fun stale(text: String) = TileStatus(TileState.STALE, text)

    private fun binary(entity: EntityState): TileStatus {
        val on = entity.state == "on"
        val text = when (entity.deviceClass) {
            "motion" -> if (on) "движение" else "движения нет"
            "door", "window" -> if (on) "открыто" else "закрыто"
            else -> if (on) "да" else "нет"
        }
        return TileStatus(if (on) TileState.ON else TileState.OFF, text)
    }

    private fun value(entity: EntityState): String {
        val state = if (NUMBER.matches(entity.state)) entity.state.replace('.', ',') else entity.state
        return if (entity.unit == null) state else "$state ${entity.unit}"
    }

    companion object {
        private const val ALIVE_STEP_MS = 30_000L
        private val NUMBER = Regex("-?\\d+(\\.\\d+)?")

        /** Restored values are stale: since the loss, or else since the channel was last known open. */
        fun decode(text: String?): TileBoard {
            val json = parseJson(text) as? JsonObject
            val entries = HashMap<String, EntityState?>()
            for ((id, value) in (json?.get("e") as? JsonObject).orEmpty()) {
                val entity = value as? JsonObject
                entries[id] = entity?.let {
                    EntityState(HaProtocol.string(it, "s").orEmpty(), HaProtocol.string(it, "u"), HaProtocol.string(it, "c"))
                }
            }
            val live = HaProtocol.string(json, "live")?.toLongOrNull()
            return TileBoard(entries, live, HaProtocol.string(json, "lost")?.toLongOrNull() ?: live)
        }
    }
}
