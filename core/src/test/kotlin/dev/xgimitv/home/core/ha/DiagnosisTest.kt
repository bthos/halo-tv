package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.status.HaLinkState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** home-assistant AC-14 and AC-7: what S4a remembers across a process restart. */
class DiagnosisTest {
    @Test
    fun theRecordSurvivesARoundTripWithoutAnyUrlTokenOrText() {
        val record = Diagnosis(
            sentAtMs = 1_000,
            errorAtMs = 2_000,
            error = HaReason.CERTIFICATE,
            route = HaRoute.NABU_CASA,
            cleartext = false,
        )
        val stored = record.encode()
        assertEquals(record, Diagnosis.decode(stored))
        assertFalse("http" in stored)
        assertFalse(HaReason.CERTIFICATE.text in stored, "a code is stored, not the wording")
        assertEquals(Diagnosis(), Diagnosis.decode(Diagnosis().encode()))
        assertEquals(Diagnosis(), Diagnosis.decode("not a record"))
    }

    @Test
    fun theHttpWarningStaysWhileTheRouteIsHttp() {
        val http = Diagnosis(sentAtMs = 1_000, route = HaRoute.OWN_ADDRESS, cleartext = true)
        assertEquals("Адрес без защиты (http): в вашей сети Wi‑Fi можно подсмотреть доступ к дому.", http.warning)
        assertEquals(http.warning, Diagnosis.decode(http.encode()).warning)
        assertNull(http.copy(cleartext = false).warning)
    }

    private val sending = Diagnosis(sentAtMs = 1_000, route = HaRoute.OWN_ADDRESS)

    @Test
    fun linkedNeedsBothSendingAndTheChannel() {
        fun Diagnosis.state(relink: Boolean = false, offline: Boolean = false) = linkState(relink, offline)
        assertEquals(HaLinkState.NO_COMMANDS, sending.state(), "never connected yet")
        val up = sending.channelUp(2_000)
        assertEquals(HaLinkState.LINKED, up.state())
        assertEquals(HaLinkState.UNREACHABLE, up.state(offline = true))
        assertEquals(HaLinkState.RELINK_NEEDED, up.state(relink = true, offline = true))
        assertEquals(HaLinkState.NO_COMMANDS, up.channelDown(HaReason.CHANNEL_NOT_OPENED, 3_000).state())
    }

    @Test
    fun theChannelRemembersSinceWhenAndWhy() {
        val up = sending.channelUp(2_000)
        // Subscribing again every five minutes does not move the time.
        assertEquals(2_000L, up.channelUp(302_000).channelSinceMs)
        val down = up.channelDown(HaReason.NO_ANSWER, 400_000).channelDown(HaReason.CHANNEL_NOT_OPENED, 401_000)
        assertNull(down.channelSinceMs)
        assertEquals(400_000L, down.channelDownSinceMs)
        assertEquals(HaReason.CHANNEL_NOT_OPENED, down.channelError)
        assertEquals(HaReason.CHANNEL_NOT_OPENED, down.error)
        assertEquals(401_000L, down.errorAtMs)
        val back = down.channelUp(500_000)
        assertEquals(500_000L, back.channelSinceMs)
        assertNull(back.channelDownSinceMs)
        assertNull(back.channelError)
        assertEquals(down.error, back.error, "the last error stays on its line")
    }

    @Test
    fun theChannelDoesNotReplaceWhySendingFailed() {
        val failed = sending.after(CheckOutcome(LinkState(), null, false, HaReason.MOBILE_APP_OFF), 2_000)
        val down = failed.channelDown(HaReason.CHANNEL_NOT_OPENED, 3_000)
        assertEquals(HaReason.MOBILE_APP_OFF, down.sendError)
        assertEquals(HaReason.CHANNEL_NOT_OPENED, down.error)
        assertEquals(down, Diagnosis.decode(down.encode()))
        assertNull(down.after(CheckOutcome(LinkState(), HaRoute.OWN_ADDRESS, false, null), 4_000).sendError)
    }

    @Test
    fun theLastCommandKeepsAFrozenNameAndNeverData() {
        val command = sending.received("command_go_home", 5_000)
        assertEquals(5_000L, command.commandAtMs)
        assertEquals("command_go_home", command.command)
        val message = command.received(null, 6_000)
        assertEquals(6_000L, message.commandAtMs)
        assertNull(message.command)
        assertFalse("private words" in sending.received("private words", 7_000).encode())
    }

    @Test
    fun theUserIsNamedAndAnAdministratorIsWarnedAbout() {
        assertNull(Diagnosis().signedInAs)
        val plain = Diagnosis().signedIn("tv", admin = false)
        assertEquals("tv (не администратор)", plain.signedInAs)
        assertNull(plain.adminWarning)
        val admin = plain.signedIn("admin", admin = true)
        assertEquals("admin (администратор)", admin.signedInAs)
        assertEquals("Это администратор. Надёжнее отдельный пользователь без прав администратора.", admin.adminWarning)
    }

    @Test
    fun theChannelSideSurvivesARoundTrip() {
        val record = sending.signedIn("tv", admin = true).received("command_go_home", 2_000).channelUp(3_000)
        assertEquals(record, Diagnosis.decode(record.encode()))
        val down = record.channelDown(HaReason.NO_ANSWER, 4_000)
        assertEquals(down, Diagnosis.decode(down.encode()))
    }
}
