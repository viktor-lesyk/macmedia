package io.macmedia.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.macMediaDataStore by preferencesDataStore(name = "macmedia_prefs")

data class SavedConnection(
    val host: String = "",
    val port: Int = 8787,
    val httpPort: Int = 8788,
    val serverName: String = "",
    val deviceId: String = "",
    val token: String = "",
    val volumeKeysForSlides: Boolean = true,
    val hapticsEnabled: Boolean = true
) {
    val isPaired: Boolean get() = host.isNotBlank() && token.isNotBlank()
}

class ConnectionPreferences(private val context: Context) {
    private object Keys {
        val HOST = stringPreferencesKey("host")
        val PORT = intPreferencesKey("port")
        val HTTP_PORT = intPreferencesKey("http_port")
        val SERVER_NAME = stringPreferencesKey("server_name")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val TOKEN = stringPreferencesKey("token")
        val VOLUME_KEYS_SLIDES = booleanPreferencesKey("volume_keys_slides")
        val HAPTICS = booleanPreferencesKey("haptics")
    }

    val savedConnection: Flow<SavedConnection> = context.macMediaDataStore.data.map { prefs ->
        SavedConnection(
            host = prefs[Keys.HOST] ?: "",
            port = prefs[Keys.PORT] ?: 8787,
            httpPort = prefs[Keys.HTTP_PORT] ?: 8788,
            serverName = prefs[Keys.SERVER_NAME] ?: "",
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            token = prefs[Keys.TOKEN] ?: "",
            volumeKeysForSlides = prefs[Keys.VOLUME_KEYS_SLIDES] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true
        )
    }

    suspend fun savePairedHost(host: String, port: Int, httpPort: Int, serverName: String, deviceId: String, token: String) {
        context.macMediaDataStore.edit { prefs ->
            prefs[Keys.HOST] = host
            prefs[Keys.PORT] = port
            prefs[Keys.HTTP_PORT] = httpPort
            prefs[Keys.SERVER_NAME] = serverName
            prefs[Keys.DEVICE_ID] = deviceId
            prefs[Keys.TOKEN] = token
        }
    }

    suspend fun clearPairing() {
        context.macMediaDataStore.edit { prefs ->
            prefs.remove(Keys.TOKEN)
            prefs.remove(Keys.DEVICE_ID)
        }
    }

    suspend fun setVolumeKeysForSlides(enabled: Boolean) {
        context.macMediaDataStore.edit { it[Keys.VOLUME_KEYS_SLIDES] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.macMediaDataStore.edit { it[Keys.HAPTICS] = enabled }
    }
}
