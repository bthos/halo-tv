package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.confirm.ArmedConfirm
import dev.xgimitv.home.core.home.HaTileSpec
import dev.xgimitv.home.core.home.HomeBuilder
import dev.xgimitv.home.core.home.PendingRequest
import dev.xgimitv.home.core.home.TileState
import dev.xgimitv.home.core.home.TileStatus
import dev.xgimitv.home.core.message.Message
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

/** The picker's groups, in its order. */
internal enum class HaGroup(val title: String) {
    LIGHTS("Свет"),
    SOCKETS("Розетки"),
    SCENES("Сцены (одно нажатие — всё сразу)"),
    COVERS("Шторы и замки"),
    SENSORS("Датчики (только показывают)"),
}

/** Cover classes that cannot let anyone in; every other class, and none, asks twice whatever the owner says. */
private val HARMLESS_COVERS = setOf("curtain", "blind", "shade", "shutter", "awning", "damper")

/**
 * The only kinds a tile can be (AC-6): what is not listed here is neither offered, stored as asking twice, nor called.
 * [service] is what OK does whatever the state; [byState] what it does in each state that names a direction, for the
 * kinds that have two. A kind with neither only shows.
 */
internal enum class HaKind(
    val domain: String,
    val service: String?,
    val group: HaGroup,
    val byState: Map<String, String> = emptyMap(),
) {
    LIGHT("light", "toggle", HaGroup.LIGHTS),
    SWITCH("switch", "toggle", HaGroup.SOCKETS),
    INPUT_BOOLEAN("input_boolean", "toggle", HaGroup.SOCKETS),
    FAN("fan", "toggle", HaGroup.SOCKETS),
    SCENE("scene", "turn_on", HaGroup.SCENES),
    SCRIPT("script", "turn_on", HaGroup.SCENES),
    BUTTON("button", "press", HaGroup.SCENES),
    COVER("cover", null, HaGroup.COVERS, mapOf("closed" to "open_cover", "open" to "close_cover")),
    LOCK("lock", null, HaGroup.COVERS, mapOf("locked" to "unlock", "unlocked" to "lock", "open" to "lock")),
    SENSOR("sensor", null, HaGroup.SENSORS),
    BINARY_SENSOR("binary_sensor", null, HaGroup.SENSORS),
    ;

    val acts get() = service != null || byState.isNotEmpty()

    val toggles get() = service == "toggle"

    /** Scenes, scripts and buttons: OK starts something that has no on and off. */
    val runs get() = service != null && !toggles

    /** Whether OK can call [action] on this kind at all. */
    fun calls(action: String) = action == service || byState.containsValue(action)

    /** The second OK cannot be taken off: a lock, or a cover that is not known to be harmless. */
    fun alwaysTwice(deviceClass: String?) = this == LOCK || this == COVER && deviceClass !in HARMLESS_COVERS

    companion object {
        fun of(entityId: String): HaKind? {
            val domain = entityId.substringBefore('.', "")
            return entries.firstOrNull { it.domain == domain }
        }
    }
}

/** What a lock's picture claims; [UNKNOWN] claims neither locked nor unlocked. */
enum class LockPicture { LOCKED, UNLOCKED, UNKNOWN }

/** A tile the owner chose; its id on Home is the entity id (D-5). [confirm]: OK twice. */
data class HaTile(val entityId: String, val name: String, val confirm: Boolean = false)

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
                if (tile.confirm) add(true)
            }
        }
    }.toString()

    /** The owner's order, at most eight; unreadable: none. */
    fun decode(text: String?): List<HaTile> = (parseJson(text) as? JsonArray).orEmpty()
        .mapNotNull { row ->
            val cells = row as? JsonArray ?: return@mapNotNull null
            val id = (cells.getOrNull(0) as? JsonPrimitive)?.content ?: return@mapNotNull null
            val name = (cells.getOrNull(1) as? JsonPrimitive)?.content ?: return@mapNotNull null
            HaTile(id, name, (cells.getOrNull(2) as? JsonPrimitive)?.content == "true")
        }
        .distinctBy { it.entityId }
        .take(HomeBuilder.MAX_HA_TILES)

    /** [nowMs] is wall-clock time, like the board's. */
    fun specs(tiles: List<HaTile>, board: TileBoard, nowMs: Long): List<HaTileSpec> = tiles.map {
        val acts = HaKind.of(it.entityId)?.acts == true
        HaTileSpec(it.entityId, it.name, board.confirmRequired(it.entityId, tiles), board.status(it.entityId, nowMs), acts)
    }

    /** What an armed tile says: for the kinds with two directions, which one the second OK takes. */
    fun armedText(action: String?): String = when (action) {
        "unlock", "open_cover" -> "открыть? OK ещё раз"
        "lock", "close_cover" -> "закрыть? OK ещё раз"
        else -> ArmedConfirm.LABEL
    }

    /** Said once after the first save (R.29); null when no tile switches anything on and off. */
    fun hint(tiles: List<HaTile>): Message? = if (tiles.any { HaKind.of(it.entityId)?.toggles == true }) {
        Message("Home Assistant · плитки добавлены", "OK на плитке слева включает и выключает")
    } else {
        null
    }
}

/**
 * The last known states of the tiles. Its times are wall-clock: the board is stored, and an age has to hold across a
 * process death. Not thread-safe: one thread owns it.
 *
 * It also holds the presses that wait for an answer. A tile never changes its value on a press: only [apply] does that.
 */
class TileBoard private constructor(
    /** A null value: the entity does not exist. */
    private val entries: HashMap<String, EntityState?>,
    /** When the channel was last known to be open. */
    private var liveMs: Long?,
    private var lostMs: Long?,
) {
    private val waiting = HashMap<String, PendingRequest>()

    /** When HA answered a press of a tile that only starts something. */
    private val sent = HashMap<String, Long>()

    /** Something [encode] gives has changed since [save]; [urgent] does not wait for its turn. */
    private var dirty = false
    private var urgent = false
    private var savedMs: Long? = null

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
        dirty = true
    }

    /** The open channel said something. True when the time to store has moved. */
    fun alive(nowMs: Long): Boolean {
        val last = liveMs
        // A clock set back counts as time passed.
        if (lostMs != null || last == null || nowMs - last in 0 until ALIVE_STEP_MS) return false
        liveMs = nowMs
        dirty = true
        return true
    }

    /** The socket is gone or closed; only the first call after a value counts. */
    fun lost(nowMs: Long) {
        if (lostMs != null) return
        lostMs = nowMs
        // The age must survive a process death.
        dirty = true
        urgent = true
    }

    /**
     * What OK on this tile would call now; null for a kind that only shows. A cover or a lock has an action only while
     * the channel is live and its state names a direction.
     */
    fun action(entityId: String): String? {
        val kind = HaKind.of(entityId) ?: return null
        if (kind.byState.isEmpty()) return kind.service
        return if (lostMs == null) kind.byState[entries[entityId]?.state] else null
    }

    /**
     * A lock's picture, from the last value HA reported and not from [status]: a press that waits for its answer keeps
     * the picture that was there. Locked only for a current `locked`.
     */
    fun lockPicture(entityId: String): LockPicture = when (if (lostMs == null) entries[entityId]?.state else null) {
        "locked" -> LockPicture.LOCKED
        "unlocked", "open", "locking", "unlocking", "opening" -> LockPicture.UNLOCKED
        else -> LockPicture.UNKNOWN
    }

    /** Whether the tile takes two OKs: the owner's mark, or a thing the mark cannot be taken off. */
    fun confirmRequired(entityId: String, tiles: List<HaTile>): Boolean {
        val kind = HaKind.of(entityId)
        if (kind == null || !kind.acts) return false
        return kind.alwaysTwice(entries[entityId]?.deviceClass) || tiles.any { it.entityId == entityId && it.confirm }
    }

    /** Whether OK on this tile sends something now: only a chosen tile with an action, one request at a time. */
    fun canPress(entityId: String, tiles: List<HaTile>): Boolean {
        val kind = HaKind.of(entityId)
        if (kind == null || !kind.acts || entityId in waiting || tiles.none { it.entityId == entityId }) return false
        // Stale, moving or jammed: no direction is known, so nothing is sent.
        if (kind.byState.isNotEmpty()) return action(entityId) != null
        // Stale or never received says nothing about now: the webhook may still work.
        if (lostMs != null || entityId !in entries) return true
        val state = entries[entityId]?.state ?: return false
        // A scene or button that was never run is `unknown`.
        return state != "unavailable" && (state != "unknown" || !kind.toggles)
    }

    /**
     * True: send it, and tell [answered] how it went. [asked] is the action the person confirmed: a cover or a lock is
     * sent only while it is still what OK does.
     */
    fun press(entityId: String, tiles: List<HaTile>, nowMs: Long, asked: String? = null): Boolean {
        if (!canPress(entityId, tiles)) return false
        if (HaKind.of(entityId)?.byState?.isNotEmpty() == true && asked != action(entityId)) return false
        val before = status(entityId, nowMs)
        sent.remove(entityId)
        waiting[entityId] = PendingRequest(before, nowMs)
        return true
    }

    fun answered(entityId: String, ok: Boolean, nowMs: Long) {
        waiting.remove(entityId)
        if (ok && HaKind.of(entityId)?.runs == true) sent[entityId] = nowMs
    }

    fun status(entityId: String, nowMs: Long): TileStatus {
        waiting[entityId]?.let { return it.shown }
        val sentMs = sent[entityId]
        if (sentMs != null && nowMs - sentMs in 0 until SENT_MS) return TileStatus(TileState.OFF, "отправлено")
        val kind = HaKind.of(entityId)
        val entity = entries[entityId]
        val lost = lostMs
        return when {
            entityId !in entries -> stale("нет связи")
            lost != null -> stale(RuText.staleSince(nowMs - lost))
            entity == null -> stale("не найдено")
            entity.state == "unavailable" -> stale("недоступно")
            kind == HaKind.LOCK -> lock(entity.state)
            kind == HaKind.COVER -> cover(entity.state)
            kind?.runs == true -> TileStatus(TileState.OFF, "запустить")
            entity.state == "unknown" -> stale("недоступно")
            kind == HaKind.BINARY_SENSOR -> binary(entity)
            kind?.toggles == true && entity.state == "on" -> TileStatus(TileState.ON, "включено")
            kind?.toggles == true && entity.state == "off" -> TileStatus(TileState.OFF, "выключено")
            else -> TileStatus(TileState.OFF, value(entity))
        }
    }

    /** In how long the board is due to be stored; null when there is nothing to write. */
    fun saveInMs(nowMs: Long): Long? {
        if (!dirty) return null
        val last = savedMs
        if (urgent || last == null) return 0
        val since = nowMs - last
        return if (since in 0 until SAVE_STEP_MS) SAVE_STEP_MS - since else 0
    }

    /** The text to store now. */
    fun save(nowMs: Long): String {
        dirty = false
        urgent = false
        savedMs = nowMs
        return encode()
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

    private fun lock(state: String) = when (state) {
        "locked" -> TileStatus(TileState.OFF, "заперто")
        "unlocked", "open" -> TileStatus(TileState.ON, "открыто")
        "locking" -> TileStatus(TileState.ON, "запирается…")
        "unlocking", "opening" -> TileStatus(TileState.ON, "открывается…")
        "jammed" -> stale("заклинило")
        else -> stale("недоступно")
    }

    private fun cover(state: String) = when (state) {
        "closed" -> TileStatus(TileState.OFF, "закрыто")
        "open" -> TileStatus(TileState.ON, "открыто")
        "opening" -> TileStatus(TileState.ON, "открывается…")
        "closing" -> TileStatus(TileState.ON, "закрывается…")
        else -> stale("недоступно")
    }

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
        /** How long «отправлено» stays. */
        const val SENT_MS = 2_000L
        private const val SAVE_STEP_MS = 30_000L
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
