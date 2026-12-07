package com.tufdora.clienteapisync.data.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tufdora.clienteapisync.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación de [SessionStore] sobre Preferences DataStore cifrando el token con [TokenCipher].
 */
@Singleton
class DataStoreSessionStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val tokenCipher: TokenCipher,
) : SessionStore {

    private val safePreferences: Flow<Preferences> = dataStore.data.catch { error ->
        if (error is IOException) {
            emit(emptyPreferences())
        } else {
            throw error
        }
    }

    override val session: Flow<Session?> = safePreferences.map { prefs ->
        val encryptedToken = prefs[KEY_ENCRYPTED_TOKEN]
        val username = prefs[KEY_USERNAME]
        if (encryptedToken == null && username == null) {
            return@map null
        }
        val token = encryptedToken?.let(tokenCipher::decrypt)
        if (token.isNullOrBlank() || username.isNullOrBlank()) {
            clearSession()
            null
        } else {
            Session(token = token, username = username)
        }
    }

    override val baseUrl: Flow<String> = safePreferences.map { prefs ->
        prefs[KEY_BASE_URL] ?: BuildConfig.DEFAULT_BASE_URL
    }

    override suspend fun saveSession(session: Session) {
        val encryptedToken = tokenCipher.encrypt(session.token)
        dataStore.edit { prefs ->
            prefs[KEY_ENCRYPTED_TOKEN] = encryptedToken
            prefs[KEY_USERNAME] = session.username
        }
    }

    override suspend fun clearSession() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ENCRYPTED_TOKEN)
            prefs.remove(KEY_USERNAME)
        }
    }

    override suspend fun setBaseUrl(baseUrl: String) {
        dataStore.edit { prefs ->
            prefs[KEY_BASE_URL] = baseUrl
        }
    }

    override suspend fun currentToken(): String? = session.first()?.token

    override suspend fun currentBaseUrl(): String = baseUrl.first()

    private companion object {
        val KEY_ENCRYPTED_TOKEN = stringPreferencesKey("encrypted_token")
        val KEY_USERNAME = stringPreferencesKey("username")
        val KEY_BASE_URL = stringPreferencesKey("base_url")
    }
}
