package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Where the weather is asked for, kept to about one kilometre (AC-25). It does not print. */
data class Place(val lat: Double, val lon: Double) {
    /** `55,75; 37,62`, for the owner's screen. */
    val text: String get() = "${two(lat).replace('.', ',')}; ${two(lon).replace('.', ',')}"

    fun encode(): String = "${two(lat)};${two(lon)}"

    override fun toString(): String = "***"

    companion object {
        private const val NUMBER = """([+-]?\d{1,3}(?:[.,]\d+)?)"""
        private const val DOTTED = """([+-]?\d{1,3}\.\d+)"""

        /** Latitude then longitude. A bare comma separates only numbers written with a point: «55,75» is one number. */
        private val FORMS = listOf(Regex("$NUMBER(?:\\s*[;,]\\s+|\\s*;\\s*|\\s+)$NUMBER"), Regex("$DOTTED,$DOTTED"))

        fun parse(text: String): Place? {
            val trimmed = text.trim()
            val match = FORMS.firstNotNullOfOrNull { it.matchEntire(trimmed) } ?: return null
            val (lat, lon) = match.destructured.toList().map { it.replace(',', '.').toDouble() }
            if (abs(lat) > 90 || abs(lon) > 180) return null
            return Place(round(lat), round(lon))
        }

        private fun round(value: Double): Double = (value * 100).roundToLong() / 100.0

        private fun two(value: Double): String {
            val hundredths = (value * 100).roundToLong()
            val sign = if (hundredths < 0) "-" else ""
            return "$sign${abs(hundredths) / 100}.${(abs(hundredths) % 100).toString().padStart(2, '0')}"
        }
    }
}

enum class Sky(val word: String) {
    CLEAR("ясно"),
    PARTLY("переменная облачность"),
    CLOUDY("облачно"),
    FOG("туман"),
    DRIZZLE("морось"),
    RAIN("дождь"),
    SNOW("снег"),
    SHOWERS("ливень"),
    THUNDER("гроза"),
}

data class WeatherNow(val temperatureC: Int, val sky: Sky, val day: Boolean)

/** https://open-meteo.com/en/docs: the current values only; the coordinates are all that is sent. */
object OpenMeteo {
    fun url(place: Place): Secret = Secret(
        "https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}" +
            "&current=temperature_2m,weather_code,is_day",
    )

    fun parse(body: String): WeatherNow? {
        val current = jsonObject(body)?.get("current") as? JsonObject ?: return null
        fun number(key: String) = current[key] as? JsonPrimitive
        val temperature = number("temperature_2m")?.doubleOrNull ?: return null
        val sky = sky(number("weather_code")?.intOrNull ?: return null) ?: return null
        val day = number("is_day")?.intOrNull ?: return null
        return WeatherNow(temperature.roundToInt(), sky, day == 1)
    }

    /** WMO codes as the provider uses them. */
    private fun sky(code: Int): Sky? = when (code) {
        0, 1 -> Sky.CLEAR
        2 -> Sky.PARTLY
        3 -> Sky.CLOUDY
        45, 48 -> Sky.FOG
        in 51..57 -> Sky.DRIZZLE
        in 61..67 -> Sky.RAIN
        in 71..77, 85, 86 -> Sky.SNOW
        in 80..82 -> Sky.SHOWERS
        95, 96, 99 -> Sky.THUNDER
        else -> null
    }
}

/** The last answer, with the place it was for. */
data class WeatherCache(val place: Place, val now: WeatherNow, val fetchedAtMs: Long) {
    fun encode(): String = JsonObject(
        mapOf(
            "place" to JsonPrimitive(place.encode()),
            "temperature" to JsonPrimitive(now.temperatureC),
            "sky" to JsonPrimitive(now.sky.name),
            "day" to JsonPrimitive(if (now.day) 1 else 0),
            "at" to JsonPrimitive(fetchedAtMs),
        ),
    ).toString()

    companion object {
        fun decode(text: String): WeatherCache? {
            val obj = jsonObject(text) ?: return null
            fun value(key: String) = obj[key] as? JsonPrimitive
            val place = value("place")?.content?.let(Place::parse) ?: return null
            val temperature = value("temperature")?.intOrNull ?: return null
            val sky = Sky.entries.firstOrNull { it.name == value("sky")?.content } ?: return null
            val day = value("day")?.intOrNull ?: return null
            val at = value("at")?.longOrNull ?: return null
            return WeatherCache(place, WeatherNow(temperature, sky, day == 1), at)
        }
    }
}

/** What the wall shows. [oldSinceMs] is when an answer that was not refreshed in time was fetched. */
data class WeatherView(val now: WeatherNow, val oldSinceMs: Long?) {
    fun label(time: (Long) -> String): String {
        val degrees = now.temperatureC
        val sign = if (degrees > 0) "+" else if (degrees < 0) "−" else ""
        val value = "$sign${abs(degrees)}°"
        return if (oldSinceMs == null) "$value ${now.sky.word}" else "$value · от ${time(oldSinceMs)}"
    }
}

object WeatherRules {
    private const val REFRESH_MS = 30 * 60_000L

    /** Five minutes of grace, so the refresh in flight does not flash «old». */
    private const val OLD_MS = 35 * 60_000L
    private const val GONE_MS = 3 * 60 * 60_000L

    fun due(place: Place?, cache: WeatherCache?, nowMs: Long): Boolean {
        if (place == null) return false
        if (cache == null || cache.place != place) return true
        val age = nowMs - cache.fetchedAtMs
        return age < 0 || age >= REFRESH_MS
    }

    /** [allowed] is «Погода» under the master switch. */
    fun view(place: Place?, cache: WeatherCache?, allowed: Boolean, scene: SceneId, nowMs: Long): WeatherView? {
        if (!allowed || scene == SceneId.PLAIN_CLOCK || cache == null || cache.place != place) return null
        val age = nowMs - cache.fetchedAtMs
        if (age > GONE_MS) return null
        return WeatherView(cache.now, cache.fetchedAtMs.takeIf { age >= OLD_MS })
    }
}

private fun jsonObject(text: String): JsonObject? = try {
    Json.parseToJsonElement(text) as? JsonObject
} catch (e: SerializationException) {
    null
}
