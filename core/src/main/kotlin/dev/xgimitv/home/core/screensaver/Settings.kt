package dev.xgimitv.home.core.screensaver

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** What the wall can show. [MUSIC] and [PLAIN_CLOCK] are never pinned: the router alone chooses them. */
enum class SceneId { SOFT_LIGHT, STARS, FIRE, CONTEXT, RAIN, MUSIC, PLAIN_CLOCK }

enum class ClockMode { NIGHT, ALWAYS, NEVER }

/** «Экран при музыке». */
enum class ScreenOffMode { ASK, AUTO, NEVER }

/** The night window, in minutes of the day; it may wrap midnight or start after it. */
data class DaySchedule(val nightStartMin: Int = 23 * 60, val nightEndMin: Int = 6 * 60)

/** [master] and one switch per networked feature; a feature touches the network only when both are on. */
data class NetworkSwitches(
    val master: Boolean = true,
    val sceneVideo: Boolean = true,
    val coverLinks: Boolean = true,
    val weather: Boolean = true,
    val lyrics: Boolean = true,
)

/** Every «Заставка» setting. [pinned] null is «Авто»; a null duration is «Без ограничения», the default. */
data class ScreensaverSettings(
    val homeOnly: Boolean = false,
    val pinned: SceneId? = null,
    val schedule: DaySchedule = DaySchedule(),
    val dayMax: Int = 100,
    val nightMax: Int = 25,
    val dayMinutes: Int? = null,
    val nightMinutes: Int? = null,
    val clock: ClockMode = ClockMode.NIGHT,
    val reasonSec: Int = 8,
    val cardsAtNight: Boolean = false,
    val cardsWithMusic: Boolean = false,
    val messages: Boolean = true,
    val screenOff: ScreenOffMode = ScreenOffMode.ASK,
    val promptDelaySec: Int = 60,
    val network: NetworkSwitches = NetworkSwitches(),
    val weatherPlace: Place? = null,
) {
    /** The values each setting offers, in the order the TV steps through them. */
    companion object {
        val DAY_MAX_STEPS = listOf(40, 60, 80, 100)
        val NIGHT_MAX_STEPS = listOf(10, 25, 40, 60)
        val DURATION_STEPS: List<Int?> = listOf(15, 30, 60, 120, null)
        val REASON_STEPS = listOf(4, 8, 15, 30)
        val PROMPT_STEPS = listOf(30, 60, 120, 300)

        /** 20:00 to 02:00, across midnight. */
        val NIGHT_START_STEPS: List<Int> = (20 * 60..26 * 60 step 30).map { it % (24 * 60) }

        /** 04:00 to 10:00. */
        val NIGHT_END_STEPS: List<Int> = (4 * 60..10 * 60 step 30).toList()
    }
}

/** [warnings] name every value that was replaced by the base one. */
class DecodedSettings(val settings: ScreensaverSettings, val warnings: List<String>)

/**
 * The settings as flat JSON: what the app keeps after a change on the TV, and the `screensaver` block of
 * `config.json`, which is the base the TV's own values overlay. Unknown keys are ignored.
 */
object SettingsCodec {
    fun encode(settings: ScreensaverSettings): String = JsonObject(fields(settings)).toString()

    /**
     * [stored] with only what differs between [before] and [after] written into it, so a change on the TV does not
     * freeze the other keys over a later `config.json`.
     */
    fun overlay(stored: String, before: ScreensaverSettings, after: ScreensaverSettings): String {
        val old = fields(before)
        val changed = fields(after).filter { (key, value) -> old[key] != value }
        return JsonObject(parse(stored).orEmpty() + changed).toString()
    }

    fun decode(text: String, base: ScreensaverSettings = ScreensaverSettings()): DecodedSettings {
        val obj = parse(text) ?: return DecodedSettings(base, listOf("screensaver settings are not a JSON object; ignored"))
        return decode(obj, base)
    }

    fun decode(obj: JsonObject, base: ScreensaverSettings = ScreensaverSettings()): DecodedSettings {
        val warnings = mutableListOf<String>()

        /** The value of [key] as [read] takes it; [fallback] when it is absent, or with a warning when it is not one. */
        fun <T> value(key: String, fallback: T, read: (JsonPrimitive) -> Accepted<T>?): T {
            val element = obj[key] ?: return fallback
            val accepted = (element as? JsonPrimitive)?.let(read)
            if (accepted == null) warnings += "screensaver.$key has a value that is not offered; ignored"
            return if (accepted == null) fallback else accepted.value
        }

        fun flag(key: String, fallback: Boolean) =
            value(key, fallback) { p -> p.takeUnless { it.isString }?.booleanOrNull?.let(::Accepted) }

        fun step(key: String, fallback: Int, steps: List<Int>) =
            value(key, fallback) { p -> p.takeUnless { it.isString }?.intOrNull?.takeIf { it in steps }?.let(::Accepted) }

        fun minutes(key: String, fallback: Int?) = value<Int?>(key, fallback) { p ->
            if (p.isString) {
                if (p.content == NEVER) Accepted(null) else null
            } else {
                p.intOrNull?.takeIf { it in ScreensaverSettings.DURATION_STEPS }?.let(::Accepted)
            }
        }

        fun time(key: String, fallback: Int, steps: List<Int>) =
            value(key, fallback) { p -> p.takeIf { it.isString }?.content?.let(::minuteOfDay)?.takeIf { it in steps }?.let(::Accepted) }

        fun <E : Enum<E>> choice(key: String, fallback: E, values: List<E>) = value(key, fallback) { p ->
            values.firstOrNull { p.isString && it.name.lowercase() == p.content }?.let(::Accepted)
        }

        val pinned = value<SceneId?>("scene", base.pinned) { p ->
            if (!p.isString) {
                null
            } else if (p.content == AUTO) {
                Accepted(null)
            } else {
                PINNABLE.firstOrNull { it.name.lowercase() == p.content }?.let { Accepted(it) }
            }
        }
        val place = value<Place?>("weather_place", base.weatherPlace) { p ->
            when {
                !p.isString -> null
                p.content.isEmpty() -> Accepted(null)
                else -> Place.parse(p.content)?.let { Accepted(it) }
            }
        }
        val settings = ScreensaverSettings(
            homeOnly = flag("enabled", base.homeOnly),
            pinned = pinned,
            schedule = DaySchedule(
                time("night_start", base.schedule.nightStartMin, ScreensaverSettings.NIGHT_START_STEPS),
                time("night_end", base.schedule.nightEndMin, ScreensaverSettings.NIGHT_END_STEPS),
            ),
            dayMax = step("day_max", base.dayMax, ScreensaverSettings.DAY_MAX_STEPS),
            nightMax = step("night_max", base.nightMax, ScreensaverSettings.NIGHT_MAX_STEPS),
            dayMinutes = minutes("day_minutes", base.dayMinutes),
            nightMinutes = minutes("night_minutes", base.nightMinutes),
            clock = choice("clock", base.clock, ClockMode.entries),
            reasonSec = step("reason_seconds", base.reasonSec, ScreensaverSettings.REASON_STEPS),
            cardsAtNight = flag("cards_at_night", base.cardsAtNight),
            cardsWithMusic = flag("cards_with_music", base.cardsWithMusic),
            messages = flag("messages", base.messages),
            screenOff = choice("screen_off", base.screenOff, ScreenOffMode.entries),
            promptDelaySec = step("prompt_seconds", base.promptDelaySec, ScreensaverSettings.PROMPT_STEPS),
            network = NetworkSwitches(
                master = flag("internet", base.network.master),
                sceneVideo = flag("scene_video", base.network.sceneVideo),
                coverLinks = flag("cover_links", base.network.coverLinks),
                weather = flag("weather", base.network.weather),
                lyrics = flag("lyrics", base.network.lyrics),
            ),
            weatherPlace = place,
        )
        return DecodedSettings(settings, warnings)
    }

    private class Accepted<T>(val value: T)

    private const val AUTO = "auto"
    private const val NEVER = "never"
    private val PINNABLE = listOf(SceneId.SOFT_LIGHT, SceneId.STARS, SceneId.FIRE, SceneId.CONTEXT, SceneId.RAIN)

    private fun parse(text: String): JsonObject? = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (e: SerializationException) {
        null
    }

    private fun minuteOfDay(text: String): Int? {
        val parts = text.split(':')
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val minute = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        return hour * 60 + minute
    }

    /** `23:30`. */
    fun timeText(minuteOfDay: Int): String =
        "${(minuteOfDay / 60).toString().padStart(2, '0')}:${(minuteOfDay % 60).toString().padStart(2, '0')}"

    private fun fields(s: ScreensaverSettings): Map<String, JsonElement> = linkedMapOf(
        "enabled" to JsonPrimitive(s.homeOnly),
        "scene" to JsonPrimitive(s.pinned?.name?.lowercase() ?: AUTO),
        "night_start" to JsonPrimitive(timeText(s.schedule.nightStartMin)),
        "night_end" to JsonPrimitive(timeText(s.schedule.nightEndMin)),
        "day_max" to JsonPrimitive(s.dayMax),
        "night_max" to JsonPrimitive(s.nightMax),
        "day_minutes" to (s.dayMinutes?.let(::JsonPrimitive) ?: JsonPrimitive(NEVER)),
        "night_minutes" to (s.nightMinutes?.let(::JsonPrimitive) ?: JsonPrimitive(NEVER)),
        "clock" to JsonPrimitive(s.clock.name.lowercase()),
        "reason_seconds" to JsonPrimitive(s.reasonSec),
        "cards_at_night" to JsonPrimitive(s.cardsAtNight),
        "cards_with_music" to JsonPrimitive(s.cardsWithMusic),
        "messages" to JsonPrimitive(s.messages),
        "screen_off" to JsonPrimitive(s.screenOff.name.lowercase()),
        "prompt_seconds" to JsonPrimitive(s.promptDelaySec),
        "internet" to JsonPrimitive(s.network.master),
        "scene_video" to JsonPrimitive(s.network.sceneVideo),
        "cover_links" to JsonPrimitive(s.network.coverLinks),
        "weather" to JsonPrimitive(s.network.weather),
        "lyrics" to JsonPrimitive(s.network.lyrics),
        "weather_place" to JsonPrimitive(s.weatherPlace?.encode().orEmpty()),
    )
}
