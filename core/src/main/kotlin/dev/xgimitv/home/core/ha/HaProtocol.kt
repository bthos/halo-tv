package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** What a webhook said. An unknown or retired id answers [GONE] or, until HA restarts, [EMPTY]. */
enum class HaAnswer { OK, GONE, EMPTY, BAD, UNREACHABLE }

sealed interface Registration {
    class Registered(val webhookId: Secret, val cloudhook: Secret?, val remoteUi: String?) : Registration

    data class Failed(val reason: HaReason) : Registration
}

/** The `mobile_app` bodies and answers. */
object HaProtocol {
    /** A harmless webhook call: a live id answers it with the configuration. */
    const val GET_CONFIG = """{"type":"get_config"}"""

    fun registrationBody(device: DeviceFacts, pushChannel: Boolean): String = buildJsonObject {
        put("device_id", HaIdentity.deviceId(device.androidId))
        put("app_id", HaIdentity.APP_ID)
        put("app_name", HaIdentity.DEVICE_NAME)
        put("app_version", device.appVersion)
        put("device_name", HaIdentity.DEVICE_NAME)
        put("manufacturer", device.manufacturer)
        put("model", device.model)
        put("os_name", "Android")
        put("os_version", device.osVersion)
        put("supports_encryption", false)
        if (pushChannel) putJsonObject("app_data") { put("push_websocket_channel", true) }
    }.toString()

    fun registration(response: HaResponse): Registration {
        response.failure?.let { return Registration.Failed(it) }
        if (response.status == 404) return Registration.Failed(HaReason.MOBILE_APP_OFF)
        if (response.status == 401) return Registration.Failed(HaReason.SIGN_IN_REJECTED)
        val json = objectOf(response.body)
        val hook = string(json, "webhook_id")
        if (response.status != 201 || hook.isNullOrBlank()) return Registration.Failed(HaReason.NO_ANSWER)
        // Both carry the key, so only https ones are taken.
        fun https(name: String) = string(json, name)?.takeIf { it.startsWith("https://") }?.trimEnd('/')
        return Registration.Registered(Secret(hook), https("cloudhook_url")?.let(::Secret), https("remote_ui_url"))
    }

    fun answer(response: HaResponse): HaAnswer = when {
        response.failure != null -> HaAnswer.UNREACHABLE
        response.status == 410 -> HaAnswer.GONE
        response.status !in 200..299 -> HaAnswer.BAD
        response.body.isEmpty() -> HaAnswer.EMPTY
        else -> HaAnswer.OK
    }

    /** `/api/config`: HA has started and `mobile_app` is loaded, so an empty webhook answer means something. */
    fun running(response: HaResponse): Boolean {
        if (response.status != 200) return false
        val json = objectOf(response.body) ?: return false
        val components = json["components"] as? JsonArray ?: return false
        return string(json, "state") == "RUNNING" && components.any { (it as? JsonPrimitive)?.content == "mobile_app" }
    }

    internal fun objectOf(text: String): JsonObject? = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (e: SerializationException) {
        null
    }

    internal fun string(json: JsonObject?, name: String): String? =
        (json?.get(name) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
}
