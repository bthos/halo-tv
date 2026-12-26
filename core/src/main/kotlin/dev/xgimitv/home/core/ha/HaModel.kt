package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret

/** Why something with Home Assistant failed; [text] is what S4a and the phone say (AC-14). */
enum class HaReason(val text: String) {
    NAME_NOT_FOUND("имя не найдено"),
    CERTIFICATE("ошибка сертификата"),
    NO_ANSWER("сервер не отвечает"),
    SIGN_IN_REJECTED("вход отклонён"),
    MOBILE_APP_OFF("в Home Assistant выключен mobile_app"),
    DEVICE_DELETED("устройство удалено в Home Assistant"),
    CHANNEL_NOT_OPENED("канал команд не открылся"),
    REMOTE_SIGN_IN_REFUSED(
        "Этому пользователю запрещён вход извне: снимите “только локальная сеть” или привяжите по локальному адресу",
    ),
}

/** One HTTP request to Home Assistant. The address may hold the webhook id and the body a token, so it does not print. */
class HaRequest(
    val method: String,
    val url: String,
    val body: String = "",
    val contentType: String = "application/json",
    val bearer: Secret? = null,
) {
    override fun toString(): String = "HaRequest($method, ***)"
}

/** What came back. [failure] is set, and [status] is 0, when there was no answer at all. */
class HaResponse(val status: Int, val body: String, val failure: HaReason? = null) {
    override fun toString(): String = "HaResponse($status, ***)"

    companion object {
        fun failed(reason: HaReason): HaResponse = HaResponse(0, "", reason)
    }
}

/** The transport: blocking, never throws. */
fun interface HaHttp {
    fun call(request: HaRequest): HaResponse
}

/** What a link keeps, encrypted on the device (AC-8). */
class HaLink(
    val base: String,
    val clientId: String,
    val refreshToken: Secret,
    val webhookId: Secret,
    val cloudhook: Secret? = null,
    val remoteUi: String? = null,
) {
    override fun toString(): String = "HaLink(***)"
}

/** What registration says about the projector. */
data class DeviceFacts(
    val androidId: String,
    val appVersion: String,
    val manufacturer: String,
    val model: String,
    val osVersion: String,
) {
    override fun toString(): String = "DeviceFacts($model)"
}
