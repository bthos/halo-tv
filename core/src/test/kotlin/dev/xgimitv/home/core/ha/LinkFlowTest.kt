package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** home-assistant AC-1: exchange the code, register, and hand back a link only when both worked. */
class LinkFlowTest {
    private fun link(ha: FakeHa) = HaFlows.link(ha, BASE, CLIENT_ID, Secret(AUTH_CODE), device)

    private fun reason(ha: FakeHa) = assertIs<LinkResult.Failed>(link(ha)).reason

    private fun FakeHa.registrations() = requests.filter { it.url.endsWith("/api/mobile_app/registrations") }

    @Test
    fun linkingStoresOnlyAfterRegistration() {
        val ha = FakeHa()
        val linked = assertIs<LinkResult.Linked>(link(ha)).link
        assertEquals(BASE, linked.base)
        assertEquals(CLIENT_ID, linked.clientId)
        assertEquals(Secret(REFRESH), linked.refreshToken)
        assertEquals(Secret(NEW_HOOK), linked.webhookId)

        assertEquals("/auth/token", ha.paths.first())
        val registration = ha.registrations().single()
        assertEquals("POST", registration.method)
        assertEquals(Secret(ACCESS), registration.bearer)
        val body = Json.parseToJsonElement(registration.body).jsonObject
        fun field(name: String) = body.getValue(name).jsonPrimitive.content
        assertEquals(HaIdentity.deviceId(device.androidId), field("device_id"))
        assertEquals(HaIdentity.APP_ID, field("app_id"))
        assertEquals("Halo TV", field("device_name"))
        assertEquals("false", field("supports_encryption"))
        assertEquals("true", body.getValue("app_data").jsonObject.getValue("push_websocket_channel").jsonPrimitive.content)
        for (required in listOf("app_name", "app_version", "manufacturer", "model", "os_name", "os_version")) {
            assertTrue(field(required).isNotBlank(), required)
        }
    }

    @Test
    fun a404RegistrationSaysMobileAppIsOff() {
        assertEquals(HaReason.MOBILE_APP_OFF, reason(FakeHa(register = ok("404: Not Found", 404))))
    }

    @Test
    fun eachFailedStepStoresNothing() {
        val refused = FakeHa(token = ok("""{"error":"invalid_request"}""", 400))
        assertEquals(HaReason.SIGN_IN_REJECTED, reason(refused))
        assertTrue(refused.registrations().isEmpty())

        val away = FakeHa(token = HaResponse.failed(HaReason.NAME_NOT_FOUND))
        assertEquals(HaReason.NAME_NOT_FOUND, reason(away))
        assertTrue(away.registrations().isEmpty())

        assertEquals(HaReason.NO_ANSWER, reason(FakeHa(register = HaResponse.failed(HaReason.NO_ANSWER))))
        // 201 without a webhook id is not a registration.
        assertIs<LinkResult.Failed>(link(FakeHa(register = ok("{}", 201))))
    }
}
