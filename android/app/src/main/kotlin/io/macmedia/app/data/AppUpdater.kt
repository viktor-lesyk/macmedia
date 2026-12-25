package io.macmedia.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import io.macmedia.app.BuildConfig
import io.macmedia.protocol.SemVer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

sealed class AppUpdateState {
    data object Idle : AppUpdateState()
    data object Checking : AppUpdateState()
    data object UpToDate : AppUpdateState()
    data class Available(val version: String, val downloadUrl: String, val useApiAsset: Boolean) : AppUpdateState()
    data object Downloading : AppUpdateState()
    data class ReadyToInstall(val version: String) : AppUpdateState()
    data class Error(val message: String) : AppUpdateState()
}

class AppUpdater(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    val currentVersion: String = BuildConfig.VERSION_NAME

    suspend fun checkForUpdates(repo: String, token: String) = withContext(Dispatchers.IO) {
        val cleanRepo = repo.trim().ifBlank { "viktor-lesyk/macmedia" }
        if (cleanRepo.split('/').size != 2) {
            _state.value = AppUpdateState.Error("Repo must be owner/name")
            return@withContext
        }
        val url = "https://api.github.com/repos/$cleanRepo/releases/latest"
        if (!SemVer.isAllowedDownloadUrl(url)) {
            _state.value = AppUpdateState.Error("Invalid GitHub URL")
            return@withContext
        }

        _state.value = AppUpdateState.Checking
        runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "MacMedia/$currentVersion")
            val cleanToken = token.trim()
            if (cleanToken.isNotEmpty()) {
                reqBuilder.header("Authorization", "Bearer $cleanToken")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 404) {
                    _state.value = AppUpdateState.Error(
                        if (cleanToken.isEmpty()) "No public release yet (add token if private)"
                        else "No release published yet"
                    )
                    return@withContext
                }
                if (resp.code == 401 || resp.code == 403) {
                    _state.value = AppUpdateState.Error("GitHub auth failed (HTTP ${resp.code})")
                    return@withContext
                }
                if (!resp.isSuccessful) {
                    _state.value = AppUpdateState.Error("GitHub HTTP ${resp.code}")
                    return@withContext
                }

                val body = resp.body?.string() ?: error("Empty response")
                val json = Json.parseToJsonElement(body).jsonObject
                val tagName = json["tag_name"]?.jsonPrimitive?.content ?: error("Missing tag_name")

                val latestVer = SemVer.parse(tagName) ?: error("Invalid release version: $tagName")
                val currentVer = SemVer.parse(currentVersion) ?: error("Invalid app version: $currentVersion")

                if (latestVer <= currentVer) {
                    _state.value = AppUpdateState.UpToDate
                    return@withContext
                }

                val assets = json["assets"]?.jsonArray ?: error("No release assets")
                val apkAsset = assets
                    .map { it.jsonObject }
                    .firstOrNull { it["name"]?.jsonPrimitive?.content == "macmedia-android.apk" }
                    ?: error("Release $tagName has no macmedia-android.apk")

                val useApi = cleanToken.isNotEmpty()
                val rawUrl = (if (useApi) apkAsset["url"]?.jsonPrimitive?.content else apkAsset["browser_download_url"]?.jsonPrimitive?.content)
                    ?: apkAsset["browser_download_url"]?.jsonPrimitive?.content
                    ?: error("Missing APK download URL")

                if (!SemVer.isAllowedDownloadUrl(rawUrl)) {
                    error("Blocked untrusted download host")
                }

                val isApiUrl = useApi && apkAsset["url"]?.jsonPrimitive?.content == rawUrl
                _state.value = AppUpdateState.Available(tagName, rawUrl, isApiUrl)
            }
        }.onFailure { err ->
            _state.value = AppUpdateState.Error(err.message ?: "Update check failed")
        }
    }

    suspend fun downloadAndInstall(token: String) = withContext(Dispatchers.IO) {
        val current = _state.value as? AppUpdateState.Available ?: return@withContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            withContext(Dispatchers.Main) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
            _state.value = AppUpdateState.Error("Enable 'Install unknown apps' for MacMedia, then tap Update again.")
            return@withContext
        }

        _state.value = AppUpdateState.Downloading
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "macmedia-android.apk")

            val reqBuilder = Request.Builder()
                .url(current.downloadUrl)
                .header("Accept", if (current.useApiAsset) "application/octet-stream" else "*/*")
                .header("User-Agent", "MacMedia/$currentVersion")
            val cleanToken = token.trim()
            if (cleanToken.isNotEmpty() && current.useApiAsset) {
                reqBuilder.header("Authorization", "Bearer $cleanToken")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!SemVer.isAllowedDownloadUrl(resp.request.url.toString())) {
                    error("Rejected redirect to untrusted host")
                }
                if (!resp.isSuccessful) {
                    error("Download failed (HTTP ${resp.code})")
                }
                val stream = resp.body?.byteStream() ?: error("Empty APK stream")
                apkFile.outputStream().use { out -> stream.copyTo(out) }
            }

            if (apkFile.length() < 100_000L) {
                error("Downloaded APK looks incomplete (${apkFile.length()} bytes)")
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            withContext(Dispatchers.Main) {
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(contentUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(installIntent)
            }
            _state.value = AppUpdateState.ReadyToInstall(current.version)
        }.onFailure { err ->
            _state.value = AppUpdateState.Error(err.message ?: "Download failed")
        }
    }
}
