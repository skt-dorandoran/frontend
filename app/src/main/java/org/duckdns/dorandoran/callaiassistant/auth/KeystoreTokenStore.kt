package org.duckdns.dorandoran.callaiassistant.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.core.content.edit
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 토큰을 Android Keystore 키로 암호화해 저장한다.
 * 키는 기기 밖으로 나가지 않고, 저장 파일은 data_extraction_rules.xml에 따라 백업과 기기 이전에서 제외된다.
 */
class KeystoreTokenStore(context: Context) : TokenStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): AuthToken? {
        val saved = prefs.getString(KEY_TOKEN, null) ?: return null
        return try {
            val bytes = Base64.decode(saved, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                loadKey() ?: error("key missing"),
                GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES)
            )
            val json = JSONObject(String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8))
            AuthToken(json.getString("token"), json.getLong("issuedAt"), json.getLong("expiresAt"))
        } catch (e: Exception) {
            // 키가 사라졌거나 파일이 손상되면 복구할 수 없으므로 접속 코드를 다시 받는다.
            Log.w(TAG, "Stored token is unreadable: ${e.javaClass.simpleName}")
            clear()
            null
        }
    }

    override fun save(token: AuthToken) {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, loadKey() ?: createKey())
            val json = JSONObject()
                .put("token", token.value)
                .put("issuedAt", token.issuedAtMs)
                .put("expiresAt", token.expiresAtMs)
            val encrypted = cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
            prefs.edit { putString(KEY_TOKEN, Base64.encodeToString(encrypted, Base64.NO_WRAP)) }
        } catch (e: Exception) {
            // 평문으로는 저장하지 않는다. 앱이 종료될 때까지는 메모리의 토큰을 쓴다.
            Log.e(TAG, "Failed to store token: ${e.javaClass.simpleName}")
            clear()
        }
    }

    override fun clear() {
        prefs.edit { remove(KEY_TOKEN) }
    }

    private fun loadKey(): SecretKey? =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.getKey(KEY_ALIAS, null) as? SecretKey

    private fun createKey(): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }

    private companion object {
        const val TAG = "KeystoreTokenStore"
        const val PREFS_NAME = "auth_prefs"
        const val KEY_TOKEN = "token"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "api_token_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
