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
    val tlsEnabled: Boolean = false,
    val certFingerprint: String = "",
    val volumeKeysForSlides: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val updateRepo: String = "viktor-lesyk/macmedia",
    val updateToken: String = ""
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
        val TLS_ENABLED = booleanPreferencesKey("tls_enabled")
        val CERT_FINGERPRINT = stringPreferencesKey("cert_fingerprint")
        val VOLUME_KEYS_SLIDES = booleanPreferencesKey("volume_keys_slides")
        val HAPTICS = booleanPreferencesKey("haptics")
        val UPDATE_REPO = stringPreferencesKey("update_repo")
        val UPDATE_TOKEN = stringPreferencesKey("update_token")
    }

    val savedConnection: Flow<SavedConnection> = context.macMediaDataStore.data.map { prefs ->
        SavedConnection(
            host = prefs[Keys.HOST] ?: "",
            port = prefs[Keys.PORT] ?: 8787,
            httpPort = prefs[Keys.HTTP_PORT] ?: 8788,
            serverName = prefs[Keys.SERVER_NAME] ?: "",
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            token = prefs[Keys.TOKEN] ?: "",
            tlsEnabled = prefs[Keys.TLS_ENABLED] ?: false,
            certFingerprint = prefs[Keys.CERT_FINGERPRINT] ?: "",
            volumeKeysForSlides = prefs[Keys.VOLUME_KEYS_SLIDES] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            updateRepo = prefs[Keys.UPDATE_REPO] ?: "viktor-lesyk/macmedia",
            updateToken = prefs[Keys.UPDATE_TOKEN] ?: ""
        )
    }

    suspend fun savePairedHost(
        host: String,
        port: Int,
        httpPort: Int,
        serverName: String,
        deviceId: String,
        token: String,
        tlsEnabled: Boolean = false,
        certFingerprint: String = ""
    ) {
        context.macMediaDataStore.edit { prefs ->
            prefs[Keys.HOST] = host
            prefs[Keys.PORT] = port
            prefs[Keys.HTTP_PORT] = httpPort
            prefs[Keys.SERVER_NAME] = serverName
            prefs[Keys.DEVICE_ID] = deviceId
            prefs[Keys.TOKEN] = token
            prefs[Keys.TLS_ENABLED] = tlsEnabled
            prefs[Keys.CERT_FINGERPRINT] = certFingerprint
        }
    }

    suspend fun clearPairing() {
        context.macMediaDataStore.edit { prefs ->
            prefs.remove(Keys.TOKEN)
            prefs.remove(Keys.DEVICE_ID)
            prefs.remove(Keys.TLS_ENABLED)
            prefs.remove(Keys.CERT_FINGERPRINT)
        }
    }

    suspend fun setVolumeKeysForSlides(enabled: Boolean) {
        context.macMediaDataStore.edit { it[Keys.VOLUME_KEYS_SLIDES] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.macMediaDataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun setUpdaterConfig(repo: String, token: String) {
        context.macMediaDataStore.edit {
            it[Keys.UPDATE_REPO] = repo.trim().ifBlank { "viktor-lesyk/macmedia" }
            it[Keys.UPDATE_TOKEN] = token.trim()
        }
    }
}
