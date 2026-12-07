package io.github.mgarmash.filex.data.secure

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.util.Base64
import kotlinx.coroutines.flow.first

internal val TOKEN_CIPHERTEXT_KEY = stringPreferencesKey("token_ciphertext")
internal val TOKEN_IV_KEY = stringPreferencesKey("token_iv")

class TokenStore internal constructor(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
) {
    constructor(
        context: Context,
        cipher: SecretCipher = AndroidKeyStoreSecretCipher(),
    ) : this(context.secureDataStore, cipher)

    suspend fun save(token: String) {
        val encrypted = cipher.encrypt(token.toByteArray(Charsets.UTF_8))
        dataStore.edit { preferences ->
            preferences[TOKEN_CIPHERTEXT_KEY] = encoder.encodeToString(encrypted.ciphertext)
            preferences[TOKEN_IV_KEY] = encoder.encodeToString(encrypted.iv)
        }
    }

    suspend fun read(): String? {
        val preferences = dataStore.data.first()
        val encodedCiphertext = preferences[TOKEN_CIPHERTEXT_KEY]
        val encodedIv = preferences[TOKEN_IV_KEY]
        if (encodedCiphertext == null && encodedIv == null) return null
        if (encodedCiphertext == null || encodedIv == null) {
            warnAndClear()
            return null
        }

        return try {
            val ciphertext = decoder.decode(encodedCiphertext)
            val iv = decoder.decode(encodedIv)
            String(cipher.decrypt(ciphertext, iv), Charsets.UTF_8)
        } catch (e: Exception) {
            if (
                e is GeneralSecurityException ||
                e is IllegalArgumentException ||
                e is IOException ||
                e is ProviderException
            ) {
                warnAndClear()
                null
            } else {
                throw e
            }
        }
    }

    suspend fun clear() {
        dataStore.edit { preferences ->
            preferences.remove(TOKEN_CIPHERTEXT_KEY)
            preferences.remove(TOKEN_IV_KEY)
        }
    }

    private suspend fun warnAndClear() {
        Log.w(TAG, "Stored token is undecryptable; clearing it")
        clear()
    }

    private companion object {
        const val TAG = "TokenStore"
        val encoder: Base64.Encoder = Base64.getEncoder()
        val decoder: Base64.Decoder = Base64.getDecoder()
    }
}
