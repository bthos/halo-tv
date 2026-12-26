package dev.xgimitv.home.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dev.xgimitv.home.core.ha.HaLink
import dev.xgimitv.home.core.setup.Secret
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The link as one sealed blob: AES-GCM with a key that never leaves the Android Keystore (AC-8). */
object HaVault {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "halo-ha"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    /** Null when the Keystore will not do it. */
    fun seal(link: HaLink): String? {
        val json = JSONObject()
            .put("base", link.base)
            .put("client", link.clientId)
            .put("refresh", link.refreshToken.value)
            .put("webhook", link.webhookId.value)
            .putOpt("cloudhook", link.cloudhook?.value)
            .putOpt("remote", link.remoteUi)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key() ?: create()) }
            val sealed = cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
            Base64.encodeToString(sealed, Base64.NO_WRAP)
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: IOException) {
            null
        } catch (e: ProviderException) {
            // How AndroidKeyStore reports a key it could not make or use.
            null
        }
    }

    /** Null when the blob cannot be opened any more; only a new link helps then. */
    fun open(sealed: String): HaLink? = try {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key()!!, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        val json = JSONObject(String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8))
        HaLink(
            json.getString("base"),
            json.getString("client"),
            Secret(json.getString("refresh")),
            Secret(json.getString("webhook")),
            json.optString("cloudhook").takeIf { it.isNotEmpty() }?.let(::Secret),
            json.optString("remote").takeIf { it.isNotEmpty() },
        )
    } catch (e: GeneralSecurityException) {
        null
    } catch (e: IOException) {
        null
    } catch (e: JSONException) {
        null
    } catch (e: RuntimeException) {
        // No key, or a blob cut short.
        null
    }

    fun forget() {
        try {
            keystore().deleteEntry(ALIAS)
        } catch (e: GeneralSecurityException) {
            // The blob is erased with the preferences; a key without it opens nothing.
        } catch (e: IOException) {
            // As above.
        }
    }

    private fun keystore() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun key(): SecretKey? = keystore().getKey(ALIAS, null) as SecretKey?

    private fun create(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }
}
