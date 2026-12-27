package dev.xgimitv.home.core.system

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val OWN = "dev.xgimitv.home"
private val STOCK = HomeCandidate("com.google.android.tvlauncher", "com.google.android.tvlauncher.MainActivity", true, 2)
private val FALLBACK = HomeCandidate("com.android.tv.settings", "com.android.tv.settings.system.FallbackHome", true, -1000)
private val OURS = HomeCandidate(OWN, "$OWN.MainActivity", false, 0)

private fun facts(
    ours: Boolean = false,
    service: ServiceState = ServiceState.OFF,
    outranks: Boolean = false,
    roleHeld: Boolean = false,
    media: Boolean = false,
) = AccessFacts(ours, service, outranks, homeRoleAvailable = true, homeRoleHeld = roleHeld, mediaGranted = media)

class AccessRowsTest {
    private fun home(facts: AccessFacts) = AccessRows.of(facts).first()

    @Test
    fun theRoleIsAskedForOnlyWhenNoSystemHomeOutranksUs() {
        assertEquals(SystemScreen.HOME_ROLE, home(facts()).screens.first())
        assertEquals(SystemScreen.ACCESSIBILITY, home(facts(outranks = true)).screens.first())
        // Held, yet HOME still goes elsewhere: asking again would do nothing.
        assertEquals(SystemScreen.ACCESSIBILITY, home(facts(roleHeld = true)).screens.first())
    }

    @Test
    fun homeIsOnAsTheDefaultHomeOrThroughTheService() {
        // The stock home disabled over adb: nothing outranks us and HOME resolves to us.
        val byDefault = home(facts(ours = true, roleHeld = true))
        assertTrue(byDefault.on)
        assertEquals(SystemScreen.HOME_CHOOSER, byDefault.screens.first())
        val byService = home(facts(service = ServiceState.ON, outranks = true))
        assertTrue(byService.on)
        assertEquals(SystemScreen.ACCESSIBILITY, byService.screens.first())
        assertFalse(home(facts(outranks = true)).on)
    }

    @Test
    fun aListedServiceThatDoesNotRunIsOffAndSaysSo() {
        val off = home(facts())
        assertFalse(off.on)
        assertFalse(off.stuck)
        // The role would otherwise come first, but the switch to toggle is in accessibility.
        val stuck = home(facts(service = ServiceState.STUCK))
        assertFalse(stuck.on)
        assertTrue(stuck.stuck)
        assertEquals(SystemScreen.ACCESSIBILITY, stuck.screens.first())
        val on = home(facts(service = ServiceState.ON))
        assertTrue(on.on)
        assertFalse(on.stuck)
        // HOME already works as the default home: nothing to repair.
        assertFalse(home(facts(ours = true, service = ServiceState.STUCK)).stuck)
    }

    @Test
    fun everyRowEndsInPlainSettings() {
        for (f in listOf(facts(), facts(outranks = true), facts(ours = true), facts(service = ServiceState.ON, media = true))) {
            AccessRows.of(f).forEach { assertEquals(SystemScreen.SETTINGS, it.screens.last()) }
        }
    }

    @Test
    fun focusMovesToTheNextRowStillOffOnlyAfterAGrant() {
        assertEquals(AccessId.HOME, AccessRows.focusAfter(AccessRows.of(facts()), AccessId.HOME))
        assertEquals(AccessId.MEDIA, AccessRows.focusAfter(AccessRows.of(facts(service = ServiceState.ON)), AccessId.HOME))
        assertEquals(AccessId.HOME, AccessRows.focusAfter(AccessRows.of(facts(media = true)), AccessId.MEDIA))
        assertNull(AccessRows.focusAfter(AccessRows.of(facts(ours = true, media = true)), AccessId.MEDIA))
    }
}

class HomeRedirectTest {
    private val homes = HomeRedirect.systemHomes(listOf(STOCK, FALLBACK, OURS), OWN)

    @Test
    fun onlyTheStockHomeWindowIsRedirected() {
        assertTrue(HomeRedirect.isStockHome(STOCK.packageName, STOCK.activity, homes))
        assertFalse(HomeRedirect.isStockHome(STOCK.packageName, "com.google.android.tvlauncher.notifications.Panel", homes))
        assertFalse(HomeRedirect.isStockHome(FALLBACK.packageName, FALLBACK.activity, homes))
        assertFalse(HomeRedirect.isStockHome(OWN, OURS.activity, homes))
        assertFalse(HomeRedirect.isStockHome(null, null, homes))
    }

    @Test
    fun aRaisedSystemPriorityOutranksUs() {
        assertTrue(HomeRedirect.outranked(listOf(STOCK, OURS), OWN))
        assertFalse(HomeRedirect.outranked(listOf(STOCK.copy(priority = 0), FALLBACK, OURS), OWN))
        assertFalse(HomeRedirect.outranked(listOf(STOCK.copy(system = false), OURS), OWN))
    }

    @Test
    fun aStockHomeThatKeepsComingBackIsLetBeAndRedirectedAgainLater() {
        val guard = RedirectGuard(limit = 3, windowMs = 10_000)
        assertEquals(listOf(true, true, true, false, false), (0..4).map { guard.allow(it * 100L) })
        assertTrue(guard.allow(20_000))
    }
}

class ResumeWaitTest {
    private val wait = ResumeWait("com.google.android.youtube.tv", startedAtMs = 1_000)
    private fun session(playback: Playback, pkg: String = "com.google.android.youtube.tv") = SessionState(pkg, playback)

    @Test
    fun playsOnceTheSameAppIsBackAndPaused() {
        assertEquals(ResumeStep.WAIT, wait.step(emptyList(), 2_000))
        assertEquals(ResumeStep.WAIT, wait.step(listOf(session(Playback.OTHER)), 3_000))
        assertEquals(ResumeStep.PLAY, wait.step(listOf(session(Playback.PAUSED)), 4_000))
    }

    @Test
    fun neverActsOnAnotherAppAPlayingSessionOrALateOne() {
        assertEquals(ResumeStep.WAIT, wait.step(listOf(session(Playback.PAUSED, "com.spotify.tv")), 2_000))
        assertEquals(ResumeStep.STOP, wait.step(listOf(session(Playback.PLAYING), session(Playback.PAUSED)), 2_000))
        assertEquals(ResumeStep.STOP, wait.step(listOf(session(Playback.PAUSED)), 1_000 + ResumeWait.TIMEOUT_MS))
    }
}

class ReconnectTest {
    private val off = NetworkState(internet = false, validated = false)
    private val connected = NetworkState(internet = true, validated = false)
    private val online = NetworkState(internet = true, validated = true)

    @Test
    fun refreshesWhenTheNetworkAppearsAndWhenItIsConfirmed() {
        assertTrue(Reconnect.refresh(off, connected))
        assertTrue(Reconnect.refresh(connected, online))
        assertFalse(Reconnect.refresh(online, online))
        assertFalse(Reconnect.refresh(online, connected))
        assertFalse(Reconnect.refresh(online, off))
    }
}
