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

    @Test
    fun theJustWatchLineAppearsOnlyWhenWatchProviderDataIsShown() {
        assertTrue(AboutData.lines(providerDataShown = true).any { "JustWatch" in it })
        assertTrue(AboutData.lines(providerDataShown = false).none { "JustWatch" in it })
    }
}
