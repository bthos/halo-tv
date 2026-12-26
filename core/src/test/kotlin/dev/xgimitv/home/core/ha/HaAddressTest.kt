package dev.xgimitv.home.core.ha

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** home-assistant AC-7: what may be typed, and which address each kind of traffic tries. */
class HaAddressTest {
    private fun accepted(text: String) = assertIs<AddressResult.Accepted>(HaAddress.parse(text), text)

    private fun refused(text: String) = assertIs<AddressResult.Refused>(HaAddress.parse(text), text).reason

    @Test
    fun aBareHostIsHttps() {
        for (text in listOf("ha.example.com", " HTTPS://ha.example.com/ ", "https://ha.example.com/lovelace/0?x=1")) {
            assertEquals(BASE, accepted(text).base, text)
            assertEquals(false, accepted(text).cleartext, text)
        }
        assertEquals("$BASE:8123", accepted("ha.example.com:8123").base)
        assertEquals(AddressRefusal.NOT_AN_ADDRESS, refused("   "))
        assertEquals(AddressRefusal.NOT_AN_ADDRESS, refused("ftp://ha.example.com"))
    }

    @Test
    fun httpIsRefusedOutsideThePrivateNetwork() {
        for (host in listOf("192.168.1.10:8123", "10.0.0.5", "172.16.0.1", "172.31.255.1", "[fd00::1]", "[::1]", "[fe80::]", "[fd00:1:2:3:4:5:6:7]", "[fd00::192.168.1.10]", "homeassistant", "ha.local", "ha.lan", "ha.home.arpa")) {
            assertEquals(true, accepted("http://$host").cleartext, host)
        }
        for (host in listOf("8.8.8.8", "172.32.0.1", "ha.example.com", "10.example.com", "192.168.1.10.example.com", "[2001:db8::1]")) {
            assertEquals(AddressRefusal.HTTPS_REQUIRED, refused("http://$host"), host)
        }
        // A login in front of the host must not make a public host look private.
        assertIs<AddressResult.Refused>(HaAddress.parse("http://192.168.1.10@ha.example.com"))
    }

    @Test
    fun anAddressNothingCanConnectToIsRefused() {
        for (host in listOf("[fd00:1]", "[fd00:::1]:8123", "[fd00::1::2]", "[::::]", "[fd00::12345]", "[1:2:3:4:5:6:7]", "[::1.2.3]", "ha.local:+80")) {
            for (scheme in listOf("http", "https")) {
                assertEquals(AddressRefusal.NOT_AN_ADDRESS, refused("$scheme://$host"), "$scheme://$host")
            }
        }
    }

    @Test
    fun webhookRoutesTryCloudhookThenRemoteThenInstance() {
        val cloud = "https://hooks.example.net/abc"
        val remote = "https://remote.example.net"
        assertEquals(
            listOf(cloud, "$remote/api/webhook/id", "$BASE/api/webhook/id"),
            HaAddress.webhookRoutes(BASE, "id", cloudhook = cloud, remoteUi = remote),
        )
        assertEquals(listOf("$BASE/api/webhook/id"), HaAddress.webhookRoutes(BASE, "id", cloudhook = null, remoteUi = null))
    }

    @Test
    fun theSocketNeverUsesACloudhook() {
        // A cloudhook cannot carry a websocket or a token refresh, so it is not even an input here.
        assertEquals(listOf(BASE, "https://remote.example.net"), HaAddress.socketBases(BASE, "https://remote.example.net"))
        assertEquals(listOf(BASE), HaAddress.socketBases(BASE, null))
    }

    @Test
    fun theSocketAddressHasItsHostPortAndTls() {
        assertEquals(SocketRoute("ha.example.com", 443, tls = true, authority = "ha.example.com"), HaAddress.socket("https://ha.example.com"))
        assertEquals(SocketRoute("192.168.1.2", 8123, tls = false, authority = "192.168.1.2:8123"), HaAddress.socket("http://192.168.1.2:8123"))
        assertEquals(SocketRoute("ha.local", 80, tls = false, authority = "ha.local"), HaAddress.socket("http://ha.local"))
        assertEquals(SocketRoute("fd00::2", 8123, tls = false, authority = "[fd00::2]:8123"), HaAddress.socket("http://[fd00::2]:8123"))
        assertEquals(SocketRoute("fd00::2", 443, tls = true, authority = "[fd00::2]"), HaAddress.socket("https://[fd00::2]"))
    }

    @Test
    fun aRemoteUiWithAPortAndAPathStillHasASocket() {
        val body = """{"webhook_id":"id","remote_ui_url":"https://remote.example.net:8123/x/"}"""
        val registered = assertIs<Registration.Registered>(HaProtocol.registration(HaResponse(201, body)))
        assertEquals("https://remote.example.net:8123", registered.remoteUi)
        assertEquals(8123, HaAddress.socket(registered.remoteUi!!).port)
    }
}
