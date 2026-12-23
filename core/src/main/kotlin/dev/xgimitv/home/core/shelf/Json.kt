package dev.xgimitv.home.core.shelf

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

// Lenient readers for responses of services we do not control: a missing or mistyped field is null, never a throw.

internal fun parseJson(text: String): JsonElement? = try {
    Json.parseToJsonElement(text.removePrefix("\uFEFF"))
} catch (e: SerializationException) {
    null
}

internal fun JsonElement?.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject

internal fun JsonElement?.array(key: String): JsonArray? = (this as? JsonObject)?.get(key) as? JsonArray

private fun JsonElement?.primitive(key: String): JsonPrimitive? = (this as? JsonObject)?.get(key) as? JsonPrimitive

/** A non-blank string, trimmed. */
internal fun JsonElement?.string(key: String): String? =
    primitive(key)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }

/** A string or a number, as text: ids come as either. */
internal fun JsonElement?.text(key: String): String? =
    primitive(key)?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.content?.trim()?.takeIf { it.isNotEmpty() }

internal fun JsonElement?.int(key: String): Int? = primitive(key)?.intOrNull

internal fun JsonElement?.double(key: String): Double? = primitive(key)?.doubleOrNull

internal fun JsonElement?.boolean(key: String): Boolean? = primitive(key)?.booleanOrNull

/** Ids from a remote response go into URLs, so only digits pass. */
internal fun isNumericId(id: String): Boolean = id.isNotEmpty() && id.length <= 18 && id.all { it in '0'..'9' }
