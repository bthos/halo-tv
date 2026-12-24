package dev.xgimitv.home.core.screensaver

import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AC-25: the place typed by the owner, what is asked of Open-Meteo, and how long an answer stays on the wall. */
class WeatherPlaceTest {
    private val moscow = Place(55.75, 37.62)

    @Test
    fun coordinatesAreReadInTheFormsAPhoneGivesThem() {
        for (text in listOf("55.751244, 37.618423", "55.75,37.62", "55,75; 37,62", " 55,75 37,62 ", "55.75;37.62", "55,75, 37,62")) {
            assertEquals(moscow, Place.parse(text), text)
        }
        assertEquals(Place(-33.87, -70.5), Place.parse("-33.87, -70.5"))
    }

    @Test
    fun whatIsNotTwoCoordinatesIsRefused() {
        // «55,75» is one number with a decimal comma, not the place 55° N 75° E.
        for (text in listOf("", "Москва", "55,75", "55.75", "91, 10", "10, 181", "1,2,3,4,5", "55.75, 37.62, 100", "https://maps.example/?q=1,2")) {
            assertNull(Place.parse(text), text)
        }
    }

    @Test
    fun aPlaceIsKeptToAboutOneKilometreAndNeverPrints() {
        val place = Place.parse("55.751244, 37.618423")!!
        assertEquals("55,75; 37,62", place.text)
        assertEquals(place, Place.parse(place.encode()))
        assertEquals("***", place.toString())
    }

    @Test
    fun onlyTheRoundedCoordinatesAreSent() {
        val url = OpenMeteo.url(Place.parse("55.751244, 37.618423")!!)
        assertEquals("***", url.toString())
        assertEquals(
            "https://api.open-meteo.com/v1/forecast?latitude=55.75&longitude=37.62&current=temperature_2m,weather_code,is_day",
            url.value,
        )
    }
}

class OpenMeteoAnswerTest {
    private fun body(temperature: String, code: Int, day: Int = 1) =
        """{"latitude":55.75,"current":{"time":"2026-01-01T12:00","interval":900,"temperature_2m":$temperature,"weather_code":$code,"is_day":$day}}"""

    @Test
    fun theCurrentTemperatureAndSkyAreRead() {
        assertEquals(WeatherNow(4, Sky.CLOUDY, day = true), OpenMeteo.parse(body("4.4", 3)))
        assertEquals(WeatherNow(-3, Sky.SNOW, day = false), OpenMeteo.parse(body("-2.6", 73, day = 0)))
    }

    @Test
    fun everyWeatherCodeOfTheProviderHasASky() {
        val expected = mapOf(
            Sky.CLEAR to listOf(0, 1),
            Sky.PARTLY to listOf(2),
            Sky.CLOUDY to listOf(3),
            Sky.FOG to listOf(45, 48),
            Sky.DRIZZLE to listOf(51, 53, 55, 56, 57),
            Sky.RAIN to listOf(61, 63, 65, 66, 67),
            Sky.SNOW to listOf(71, 73, 75, 77, 85, 86),
            Sky.SHOWERS to listOf(80, 81, 82),
            Sky.THUNDER to listOf(95, 96, 99),
        )
        for ((sky, codes) in expected) for (code in codes) assertEquals(sky, OpenMeteo.parse(body("1", code))?.sky, "code $code")
    }

    @Test
    fun anAnswerWithoutTheValuesIsNoWeather() {
        for (answer in listOf("", "<html>", "{}", """{"error":true,"reason":"x"}""", body("null", 3), body("4", 42))) {
            assertNull(OpenMeteo.parse(answer), answer)
        }
    }
}

class WeatherOnTheWallTest {
    private val place = Place(55.75, 37.62)
    private val zone = ZoneOffset.UTC
    private val at = Instant.parse("2026-01-01T19:40:00Z").toEpochMilli()
    private val cache = WeatherCache(place, WeatherNow(4, Sky.CLOUDY, day = false), at)
    private val minute = 60_000L

    private fun view(
        afterMin: Long,
        allowed: Boolean = true,
        scene: SceneId = SceneId.FIRE,
        where: Place? = place,
    ) = WeatherRules.view(where, cache, allowed, scene, at + afterMin * minute)

    private fun label(view: WeatherView?) = view!!.label { Instant.ofEpochMilli(it).atZone(zone).toLocalTime().toString() }

    @Test
    fun aFreshAnswerShowsTemperatureAndSky() {
        assertEquals("+4° облачно", label(view(30)))
        assertNull(view(30)!!.oldSinceMs)
    }

    @Test
    fun anOldAnswerSaysFromWhenForUpToThreeHoursAndThenGoes() {
        // A few minutes of grace: the half-hourly refresh must not flash «old» while it is on its way.
        assertNull(view(34)!!.oldSinceMs)
        assertEquals("+4° · от 19:40", label(view(36)))
        assertNotNull(view(180))
        assertNull(view(181))
    }

    @Test
    fun theSignFollowsTheTemperature() {
        fun at(temperature: Int) = label(WeatherView(WeatherNow(temperature, Sky.CLEAR, day = true), null))
        assertEquals("−12° ясно", at(-12))
        assertEquals("0° ясно", at(0))
    }

    @Test
    fun switchedOffNothingIsShownEvenFromTheCache() {
        assertNull(view(1, allowed = false))
    }

    @Test
    fun theFallbackClockAndAnotherPlaceShowNoWeather() {
        assertNull(view(1, scene = SceneId.PLAIN_CLOCK))
        assertNull(view(1, where = Place(59.94, 30.31)))
        assertNull(view(1, where = null))
        assertNull(WeatherRules.view(place, null, true, SceneId.FIRE, at))
    }

    @Test
    fun aRefreshIsDueAtMostEveryHalfHour() {
        assertTrue(WeatherRules.due(place, null, at))
        assertFalse(WeatherRules.due(place, cache, at + 30 * minute - 1))
        assertTrue(WeatherRules.due(place, cache, at + 30 * minute))
        assertTrue(WeatherRules.due(Place(59.94, 30.31), cache, at + minute), "the place changed")
        assertTrue(WeatherRules.due(place, cache, at - 60 * minute), "the clock was set back")
        assertFalse(WeatherRules.due(null, null, at), "no place, no request")
    }

    @Test
    fun theCacheSurvivesARestart() {
        assertEquals(cache, WeatherCache.decode(cache.encode()))
        assertNull(WeatherCache.decode("broken"))
    }
}
