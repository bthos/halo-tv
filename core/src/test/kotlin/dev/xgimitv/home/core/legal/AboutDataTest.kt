package dev.xgimitv.home.core.legal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * media-shelf AC-9. The TMDB notice is a licence condition: wording copied from https://www.themoviedb.org/api-terms-of-use
 * (read 2026-12-19, terms last updated 2023-10-20, section 3). The mockup's Russian-only paraphrase is not what the terms require.
 */
class AboutDataTest {
    private val tmdbNotice =
        "This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by TMDB."

    @Test
    fun theTmdbNoticeIsTheRequiredEnglishSentenceVerbatim() {
        assertEquals(tmdbNotice, AboutData.TMDB_NOTICE)
        assertTrue(AboutData.lines(providerDataShown = false).contains(tmdbNotice))
    }

    /** media-shelf AC-23. */
    @Test
    fun theRtveNoticeIsAlwaysShown() {
        assertEquals(
            "Названия, изображения и расписание RTVE принадлежат RTVE. Полка неофициальная и использует открытые веб-адреса RTVE для личного пользования.",
            AboutData.RTVE_NOTICE,
        )
        assertTrue(AboutData.lines(providerDataShown = false).contains(AboutData.RTVE_NOTICE))
        assertTrue(AboutData.lines(providerDataShown = true).contains(AboutData.RTVE_NOTICE))
    }

    @Test
    fun theJustWatchLineAppearsOnlyWhenWatchProviderDataIsShown() {
        assertTrue(AboutData.lines(providerDataShown = true).any { "JustWatch" in it })
        assertTrue(AboutData.lines(providerDataShown = false).none { "JustWatch" in it })
    }

    /** ambient-screensaver AC-8: the CC BY-SA 4.0 credit of «Мягкий свет». */
    @Test
    fun theSoftLightClipIsCreditedWithAuthorSourceLicenceAndChanges() {
        val about = AboutData.lines(providerDataShown = false).single { "«Мягкий свет»" in it }
        for (word in listOf(
            "Afternoon Shadows", "Chris Hunkeler", "flickr.com/photos/14913305@N00/55036903230/",
            "CC BY-SA 4.0", "creativecommons.org/licenses/by-sa/4.0/", "Изменено:",
        )) assertTrue(word in about, word)
    }

    /** virtual-window AC-20: said whether or not «Предложения» brought any provider data. */
    @Test
    fun theViewListAndItsPicturesAreDisclosedWithWhoSeesTheAddress() {
        for (shown in listOf(false, true)) {
            val about = AboutData.lines(providerDataShown = shown).single { "«Окно»" in it }
            for (word in listOf("GitHub", "YouTube", "IP")) assertTrue(word in about, word)
        }
    }
}
