package com.lankyjames.underscore.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import com.lankyjames.underscore.weather.WeatherPlace
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.dataStore by preferencesDataStore(name = "ambience")

/**
 * App settings in DataStore. The Plex token is stored only as AES-GCM ciphertext under a
 * non-exportable Android Keystore key; it is never logged. Backups are disabled in the
 * manifest, so neither the ciphertext nor the client identifier leaves the device.
 */
class AppStore(context: Context) {

    private val dataStore = context.applicationContext.dataStore
    private val cipher = TokenCipher()

    /** Stable per-install X-Plex-Client-Identifier; created on first use. */
    suspend fun clientIdentifier(): String {
        var id = ""
        dataStore.edit { prefs -> id = prefs[CLIENT_ID] ?: UUID.randomUUID().toString().also { prefs[CLIENT_ID] = it } }
        return id
    }

    suspend fun authToken(): String? =
        read(AUTH_TOKEN)?.let { withContext(Dispatchers.IO) { cipher.decrypt(it) } }

    suspend fun setAuthToken(token: String?) {
        val encrypted = token?.let { withContext(Dispatchers.IO) { cipher.encrypt(it) } }
        write(AUTH_TOKEN, encrypted)
    }

    suspend fun selectedServerId(): String? = read(SERVER_ID)

    /** Changing server forgets the library choice, since library keys are per server. */
    suspend fun setSelectedServerId(id: String?) {
        dataStore.edit { prefs ->
            if (prefs[SERVER_ID] != id) prefs.remove(LIBRARY_KEY)
            if (id == null) prefs.remove(SERVER_ID) else prefs[SERVER_ID] = id
        }
    }

    suspend fun selectedLibraryKey(): String? = read(LIBRARY_KEY)

    suspend fun setSelectedLibraryKey(key: String?) = write(LIBRARY_KEY, key)

    /** Weather location chosen in Settings (Open-Meteo geocoding result), or null. */
    suspend fun weatherPlace(): WeatherPlace? =
        read(WEATHER_PLACE)?.let { runCatching { Json.decodeFromString<WeatherPlace>(it) }.getOrNull() }

    suspend fun setWeatherPlace(place: WeatherPlace?) = write(WEATHER_PLACE, place?.let { Json.encodeToString(it) })

    /** The last video played from one library on one server (its ratingKey). */
    suspend fun lastPlayed(serverId: String, libraryKey: String): String? = read(lastPlayedKey(serverId, libraryKey))

    suspend fun setLastPlayed(serverId: String, libraryKey: String, ratingKey: String) =
        write(lastPlayedKey(serverId, libraryKey), ratingKey)

    private fun lastPlayedKey(serverId: String, libraryKey: String) =
        stringPreferencesKey("last_played:$serverId:$libraryKey")

    private suspend fun read(key: Preferences.Key<String>): String? = dataStore.data.first()[key]

    private suspend fun write(key: Preferences.Key<String>, value: String?) {
        dataStore.edit { if (value == null) it.remove(key) else it[key] = value }
    }

    private companion object {
        val CLIENT_ID = stringPreferencesKey("plex_client_identifier")
        val AUTH_TOKEN = stringPreferencesKey("plex_auth_token_enc")
        val SERVER_ID = stringPreferencesKey("plex_server_id")
        val LIBRARY_KEY = stringPreferencesKey("plex_library_key")
        val WEATHER_PLACE = stringPreferencesKey("weather_place")
    }
}

/** AES-256-GCM with a Keystore key. Stored form: base64(iv || ciphertext+tag). */
private class TokenCipher {

    private val keyStore by lazy { KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) } }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(plain.toByteArray()))
    }

    /** Null if the data or key is unusable (e.g. key wiped); the caller then signs in again. */
    fun decrypt(stored: String): String? = try {
        val bytes = Base64.getDecoder().decode(stored)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
        }
        String(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE))
    } catch (e: GeneralSecurityException) {
        Log.w("Underscore", "Stored Plex token could not be decrypted; signing in again", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.w("Underscore", "Stored Plex token is malformed; signing in again")
        null
    }

    private fun key(): SecretKey =
        (keyStore.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply {
                init(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build(),
                )
            }
            .generateKey()

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "plex_token_aes"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
