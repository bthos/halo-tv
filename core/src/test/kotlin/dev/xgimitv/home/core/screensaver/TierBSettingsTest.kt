package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.legal.AboutData
import dev.xgimitv.home.core.setup.CheckResult
import dev.xgimitv.home.core.setup.PageRequest
import dev.xgimitv.home.core.setup.SetupAction
import dev.xgimitv.home.core.setup.SetupMode
import dev.xgimitv.home.core.setup.SetupSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AC-16, AC-18: the two new switches and the weather place. */
class TierBSettingsTest {
    @Test
    fun theNewSwitchesAreOnAndNoPlaceIsSetByDefault() {
        val s = ScreensaverSettings()
        assertTrue(s.network.weather)
        assertTrue(s.network.lyrics)
        assertNull(s.weatherPlace)
    }

    @Test
    fun theySurviveASaveAndALoad() {
        val changed = ScreensaverSettings(
            network = NetworkSwitches(weather = false, lyrics = false),
            weatherPlace = Place(55.75, 37.62),
        )
        val loaded = SettingsCodec.decode(SettingsCodec.encode(changed))
        assertEquals(changed, loaded.settings)
        assertEquals(emptyList(), loaded.warnings)
    }

    @Test
    fun aPlaceThatIsNotOneKeepsTheBaseAndSaysSoWithoutQuotingIt() {
        val base = ScreensaverSettings(weatherPlace = Place(55.75, 37.62))
        val decoded = SettingsCodec.decode("""{"weather_place":"200;10"}""", base)
        assertEquals(base, decoded.settings)
        assertTrue(decoded.warnings.any { "weather_place" in it })
        assertFalse(decoded.warnings.any { "200" in it })
    }

    @Test
    fun eachNewFeatureHasItsOwnSwitchUnderTheMaster() {
        fun allowed(switches: NetworkSwitches) = NetworkGate { switches }.let {
            it.allows(NetFeature.WEATHER) to it.allows(NetFeature.LYRICS)
        }
        assertEquals(true to true, allowed(NetworkSwitches()))
        assertEquals(false to true, allowed(NetworkSwitches(weather = false)))
        assertEquals(true to false, allowed(NetworkSwitches(lyrics = false)))
        assertEquals(false to false, allowed(NetworkSwitches(master = false)))
    }

    @Test
    fun aboutDataCarriesTheWeatherAttributionAndNamesTheLyricsSource() {
        val lines = AboutData.lines(providerDataShown = false)
        assertTrue(lines.any { "Open-Meteo" in it && "CC BY 4.0" in it })
        assertTrue(lines.any { "LRCLIB" in it })
    }
}

/** AC-25: the place is typed on the phone page the TV serves, or in the field under the code on the TV. */
class PlaceEntryTest {
    private val session = SetupSession(SetupMode.PLACE, 0) { "code" }

    private fun get() = (session.handle(PageRequest("GET", "/code", "")) as SetupAction.Reply).response.body

    @Test
    fun thePhonePageAsksForCoordinatesAndSaysWhereTheyGo() {
        val page = get()
        assertTrue("Место для погоды" in page)
        assertTrue("Open-Meteo" in page)
        assertFalse("M3U" in page)
    }

    @Test
    fun whatThePhoneSendsIsHandedToTheCheck() {
        val action = session.handle(PageRequest("POST", "/code", "v=55.75%2C+37.62"))
        assertEquals("55.75, 37.62", (action as SetupAction.Check).value.value)
    }

    @Test
    fun aRefusedValueStaysInTheFieldToBeCorrected() {
        session.submitFromTv("55,75")
        val page = session.finish(CheckResult.REJECTED).body
        assertTrue("55,75</textarea>" in page)
        assertTrue("class=\"msg bad\"" in page)
    }

    @Test
    fun anAcceptedPlaceIsConfirmed() {
        session.submitFromTv("55.75, 37.62")
        assertTrue("Место сохранено" in session.finish(CheckResult.ACCEPTED).body)
    }
}
