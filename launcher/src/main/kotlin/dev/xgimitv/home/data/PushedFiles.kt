package dev.xgimitv.home.data

import android.content.Context
import android.util.Log
import dev.xgimitv.home.core.config.Config
import dev.xgimitv.home.core.config.ConfigParser
import dev.xgimitv.home.core.config.ConfigResult
import dev.xgimitv.home.core.tip.IntentCard
import dev.xgimitv.home.core.tip.IntentCardParser
import java.io.File
import java.io.IOException

/**
 * `config.json` and `cards.json`, pushed by the owner over adb into the app's external files folder
 * (`/sdcard/Android/data/dev.xgimitv.home/files/`). Parser messages quote the input, which can hold secrets, so they
 * are never logged or shown.
 */
class PushedFiles(context: Context) {
    /** Null when external storage is unavailable. */
    val directory: File? = context.getExternalFilesDir(null)

    fun config(): Config {
        val text = read(CONFIG) ?: return Config()
        return when (val result = ConfigParser.parse(text)) {
            is ConfigResult.Valid -> {
                if (result.warnings.isNotEmpty()) Log.w(TAG, "$CONFIG: ${result.warnings.size} values ignored")
                result.config
            }
            is ConfigResult.Invalid -> {
                Log.w(TAG, "$CONFIG ignored: not a valid schema ${ConfigParser.SCHEMA} file")
                Config()
            }
        }
    }

    fun cards(): List<IntentCard> {
        val parsed = IntentCardParser.parse(read(CARDS) ?: return emptyList())
        if (parsed.warnings.isNotEmpty()) Log.w(TAG, "$CARDS: ${parsed.warnings.size} problems")
        return parsed.cards
    }

    private fun read(name: String): String? {
        val file = File(directory ?: return null, name)
        if (!file.isFile) return null
        return try {
            file.readText()
        } catch (e: IOException) {
            Log.w(TAG, "$name cannot be read")
            null
        }
    }

    companion object {
        const val CONFIG = "config.json"
        const val CARDS = "cards.json"
        private const val TAG = "HaloTV"
    }
}
