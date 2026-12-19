package dev.xgimitv.home.core.config

import dev.xgimitv.home.core.launch.LaunchAction
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * `config.json` is edited by hand on a PC, so a bad value must never block Home: it is dropped, a default is used and
 * a warning says so. Only broken JSON or a schema other than 1 makes the whole file [ConfigResult.Invalid].
 */
object ConfigParser {
    const val SCHEMA = 1
    const val MAX_DOCK = 6
    const val DEFAULT_COLUMNS = 6
    val COLUMNS_RANGE = 3..10

    fun parse(json: String): ConfigResult {
        val root = try {
            Json.parseToJsonElement(json.removePrefix("\uFEFF")) // Windows editors save a byte-order mark
        } catch (e: SerializationException) {
            return ConfigResult.Invalid("config.json is not valid JSON: ${e.message}")
        }
        val obj = root as? JsonObject ?: return ConfigResult.Invalid("config.json must be a JSON object")
        val schema = (obj["schema"] as? JsonPrimitive)?.intOrNull
        if (schema != SCHEMA) return ConfigResult.Invalid("unsupported config schema: $schema (expected $SCHEMA)")

        val warnings = mutableListOf<String>()
        val dock = strings(obj["dock"], "dock", warnings).let {
            if (it.size > MAX_DOCK) {
                warnings += "dock has ${it.size} entries; only the first $MAX_DOCK are used"
                it.take(MAX_DOCK)
            } else {
                it
            }
        }
        val hidden = strings(obj["hidden"], "hidden", warnings).toSet()
        val renames = renames(obj["renames"], warnings)
        val columns = columns(obj["columns"], warnings)
        val openOnStart = openOnStart(obj["open_on_start"], warnings)
        return ConfigResult.Valid(Config(dock, hidden, renames, columns, openOnStart), warnings)
    }

    private fun strings(element: JsonElement?, key: String, warnings: MutableList<String>): List<String> {
        if (element == null) return emptyList()
        if (element !is JsonArray) {
            warnings += "$key must be a list of strings; ignored"
            return emptyList()
        }
        return element.mapNotNull { item ->
            val text = (item as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            if (text.isNullOrEmpty()) warnings += "$key has an entry that is not a non-empty string; skipped"
            text?.takeIf { it.isNotEmpty() }
        }
    }

    private fun renames(element: JsonElement?, warnings: MutableList<String>): Map<String, String> {
        if (element == null) return emptyMap()
        if (element !is JsonObject) {
            warnings += "renames must be an object of package -> name; ignored"
            return emptyMap()
        }
        val out = LinkedHashMap<String, String>()
        for ((pkg, value) in element) {
            val name = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            if (!name.isNullOrEmpty()) out[pkg] = name
        }
        return out
    }

    private fun columns(element: JsonElement?, warnings: MutableList<String>): Int {
        if (element == null) return DEFAULT_COLUMNS
        val n = (element as? JsonPrimitive)?.intOrNull
        if (n == null || n !in COLUMNS_RANGE) {
            warnings += "columns must be a whole number in $COLUMNS_RANGE; using $DEFAULT_COLUMNS"
            return DEFAULT_COLUMNS
        }
        return n
    }

    private fun openOnStart(element: JsonElement?, warnings: MutableList<String>): LaunchAction? {
        if (element == null) return null
        val action = (element as? JsonPrimitive)?.contentOrNull?.let(LaunchAction::parse)
        if (action == null) warnings += "open_on_start is not a valid action (app:<pkg>, input:hdmi1, intent:<uri>); ignored"
        return action
    }
}
