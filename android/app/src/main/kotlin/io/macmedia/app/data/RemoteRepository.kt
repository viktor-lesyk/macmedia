package io.macmedia.app.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Base64
import java.io.ByteArrayOutputStream
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.android.gms.wearable.Wearable
import io.macmedia.app.bluetooth.BluetoothHidController
import io.macmedia.app.media.MacMediaSessionService
import io.macmedia.protocol.Envelope
import io.macmedia.protocol.EnvelopeFactory
import io.macmedia.protocol.MacMediaJson
import io.macmedia.protocol.MediaCommandPayload
import io.macmedia.protocol.MediaStatePayload
import io.macmedia.protocol.PairSuccessPayload
import io.macmedia.protocol.PresentationCommandPayload
import io.macmedia.protocol.PresentationStatePayload
import io.macmedia.protocol.SystemCommandPayload
import io.macmedia.protocol.WearCompactState
import io.macmedia.protocol.WearPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.decodeFromJsonElement

class RemoteRepository(
    private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val prefs = ConnectionPreferences(context)
    val discovery = MacDiscovery(context)
    val updater = AppUpdater(context)
    val bluetoothHid = BluetoothHidController(context)
    private val wsClient = MacWebSocketClient(scope)

    val status: StateFlow<ConnectionStatus> = wsClient.status

    private val _saved = MutableStateFlow(SavedConnection())
    val saved: StateFlow<SavedConnection> = _saved.asStateFlow()

    private val _mediaState = MutableStateFlow(MediaStatePayload())
    val mediaState: StateFlow<MediaStatePayload> = _mediaState.asStateFlow()

    private val _presentationState = MutableStateFlow(PresentationStatePayload())
    val presentationState: StateFlow<PresentationStatePayload> = _presentationState.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private var pendingHost: String = ""
    private var pendingPort: Int = 8787
    private var pendingHttpPort: Int = 8788
    private var pendingTlsEnabled: Boolean = false
    private var pendingCertFingerprint: String = ""
    private var controllerFuture: ListenableFuture<MediaController>? = null
    @Volatile
    private var lastArtworkSource: String? = null
    @Volatile
    private var lastWearArtwork: String? = null
    @Volatile
    private var lastLocalVolumeChangeElapsedMs: Long = 0L

    init {
        scope.launch {
            prefs.savedConnection.collect { conn ->
                _saved.value = conn
            }
        }
        scope.launch {
            wsClient.incoming.collect { handleIncoming(it) }
        }
        scope.launch {
            val initial = prefs.savedConnection.first()
            if (initial.isPaired) {
                pendingHost = initial.host
                pendingPort = initial.port
                pendingHttpPort = initial.httpPort
                pendingTlsEnabled = initial.tlsEnabled
                pendingCertFingerprint = initial.certFingerprint
                wsClient.connectWithToken(
                    host = initial.host,
                    port = initial.port,
                    token = initial.token,
                    tlsEnabled = initial.tlsEnabled,
                    certFingerprint = initial.certFingerprint
                )
            }
        }
        discovery.start()
    }

    fun pairWithCode(
        host: String,
        port: Int,
        httpPort: Int,
        code: String,
        tlsEnabled: Boolean = false,
        certFingerprint: String? = null
    ) {
        _lastError.value = null
        pendingHost = host.trim()
        pendingPort = port
        pendingHttpPort = httpPort
        pendingTlsEnabled = tlsEnabled
        pendingCertFingerprint = certFingerprint?.trim()?.lowercase().orEmpty()
        wsClient.connectAndPair(
            host = pendingHost,
            port = pendingPort,
            code = code.trim(),
            tlsEnabled = pendingTlsEnabled,
            certFingerprint = pendingCertFingerprint.ifBlank { null }
        )
    }

    fun reconnectSaved() {
        val current = _saved.value
        if (current.isPaired) {
            pendingHost = current.host
            pendingPort = current.port
            pendingHttpPort = current.httpPort
            pendingTlsEnabled = current.tlsEnabled
            pendingCertFingerprint = current.certFingerprint
            wsClient.connectWithToken(
                host = current.host,
                port = current.port,
                token = current.token,
                tlsEnabled = current.tlsEnabled,
                certFingerprint = current.certFingerprint.ifBlank { null }
            )
        }
    }

    fun disconnectAndForget() {
        wsClient.disconnect()
        scope.launch {
            prefs.clearPairing()
            pushStateToWatch()
        }
    }

    fun clearError() {
        _lastError.value = null
    }

    fun sendMediaAction(
        action: String,
        sourceId: String? = null,
        positionMs: Long? = null,
        deltaMs: Long? = null,
        volume: Int? = null
    ) {
        when (action) {
            "SET_VOLUME" -> if (volume != null) {
                val clamped = volume.coerceIn(0, 100)
                lastLocalVolumeChangeElapsedMs = SystemClock.elapsedRealtime()
                _mediaState.value = _mediaState.value.copy(
                    systemVolume = clamped,
                    muted = if (clamped > 0) false else _mediaState.value.muted
                )
                scope.launch { pushStateToWatch() }
            }
            "VOLUME_UP" -> {
                lastLocalVolumeChangeElapsedMs = SystemClock.elapsedRealtime()
                _mediaState.value = _mediaState.value.copy(
                    systemVolume = (_mediaState.value.systemVolume + 6).coerceIn(0, 100),
                    muted = false
                )
                scope.launch { pushStateToWatch() }
            }
            "VOLUME_DOWN" -> {
                lastLocalVolumeChangeElapsedMs = SystemClock.elapsedRealtime()
                _mediaState.value = _mediaState.value.copy(
                    systemVolume = (_mediaState.value.systemVolume - 6).coerceIn(0, 100)
                )
                scope.launch { pushStateToWatch() }
            }
            "TOGGLE_MUTE" -> {
                lastLocalVolumeChangeElapsedMs = SystemClock.elapsedRealtime()
                _mediaState.value = _mediaState.value.copy(muted = !_mediaState.value.muted)
                scope.launch { pushStateToWatch() }
            }
        }
        val targetSource = sourceId ?: _mediaState.value.selectedSourceId ?: _mediaState.value.activeSourceId
        wsClient.send(
            EnvelopeFactory.mediaCommand(
                MediaCommandPayload(
                    action = action,
                    sourceId = if (action in listOf("REFRESH", "TOGGLE_MUTE", "SET_VOLUME", "VOLUME_UP", "VOLUME_DOWN")) null else targetSource,
                    positionMs = positionMs,
                    deltaMs = deltaMs,
                    volume = volume?.coerceIn(0, 100)
                )
            )
        )
    }

    fun sendPresentationAction(action: String, includePreview: Boolean? = null) {
        wsClient.send(
            EnvelopeFactory.presentationCommand(
                PresentationCommandPayload(action = action, includePreview = includePreview)
            )
        )
    }

    fun sendSystemAction(action: String, volume: Int? = null, key: String? = null, dx: Double? = null, dy: Double? = null) {
        wsClient.send(
            EnvelopeFactory.systemCommand(
                SystemCommandPayload(action = action, volume = volume, key = key, dx = dx, dy = dy)
            )
        )
    }

    fun setVolumeKeysForSlides(enabled: Boolean) {
        scope.launch { prefs.setVolumeKeysForSlides(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        scope.launch { prefs.setHapticsEnabled(enabled) }
    }

    fun setUpdaterConfig(repo: String, token: String) {
        scope.launch { prefs.setUpdaterConfig(repo, token) }
    }

    fun checkForUpdates() {
        val current = _saved.value
        scope.launch { updater.checkForUpdates(current.updateRepo, current.updateToken) }
    }

    fun installUpdate() {
        val current = _saved.value
        scope.launch { updater.downloadAndInstall(current.updateToken) }
    }

    private suspend fun handleIncoming(env: Envelope) {
        when {
            env.type == "auth.pair" && env.status == "ok" && env.payload != null -> {
                val res = runCatching { MacMediaJson.decodeFromJsonElement<PairSuccessPayload>(env.payload!!) }.getOrNull()
                if (res != null) {
                    prefs.savePairedHost(
                        host = pendingHost,
                        port = pendingPort,
                        httpPort = pendingHttpPort,
                        serverName = res.serverName,
                        deviceId = res.deviceId,
                        token = res.token,
                        tlsEnabled = pendingTlsEnabled,
                        certFingerprint = pendingCertFingerprint
                    )
                    wsClient.setAuthenticated(res.token)
                    _lastError.value = null
                    ensureMediaSessionService()
                    pushStateToWatch()
                }
            }
            env.type == "auth.authenticate" && env.status == "ok" -> {
                wsClient.setAuthenticated(null)
                _lastError.value = null
                ensureMediaSessionService()
                pushStateToWatch()
            }
            env.type == "media.state" && env.payload != null -> {
                runCatching { MacMediaJson.decodeFromJsonElement<MediaStatePayload>(env.payload!!) }
                    .onSuccess { incoming ->
                        val sinceLocalVol = SystemClock.elapsedRealtime() - lastLocalVolumeChangeElapsedMs
                        val merged = if (sinceLocalVol < 450L) {
                            incoming.copy(
                                systemVolume = _mediaState.value.systemVolume,
                                muted = _mediaState.value.muted
                            )
                        } else {
                            incoming
                        }
                        _mediaState.value = merged
                        if (merged.sources.isNotEmpty()) {
                            ensureMediaSessionService()
                        }
                        pushStateToWatch()
                    }
            }
            env.type == "presentation.state" && env.payload != null -> {
                runCatching { MacMediaJson.decodeFromJsonElement<PresentationStatePayload>(env.payload!!) }
                    .onSuccess {
                        _presentationState.value = it
                        pushStateToWatch()
                    }
            }
            env.kind == "error" -> {
                val msg = env.error?.message ?: "Unknown error"
                _lastError.value = msg
                if (env.error?.code == "UNAUTHORIZED") {
                    prefs.clearPairing()
                    wsClient.markPairRequired()
                    pushStateToWatch()
                }
            }
        }
    }

    private fun ensureMediaSessionService() {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        mainExecutor.execute {
            if (controllerFuture != null) return@execute
            runCatching {
                val token = SessionToken(context, ComponentName(context, MacMediaSessionService::class.java))
                val future = MediaController.Builder(context, token).buildAsync()
                controllerFuture = future
                future.addListener({
                    if (runCatching { future.get() }.isFailure) {
                        controllerFuture = null
                    }
                }, mainExecutor)
            }
        }
    }

    suspend fun pushStateToWatch() {
        val media = _mediaState.value
        val current = media.currentSource()
        val pres = _presentationState.value
        val compact = WearCompactState(
            connected = status.value == ConnectionStatus.AUTHENTICATED,
            serverName = _saved.value.serverName.ifBlank { "Mac" },
            title = current?.title ?: "Nothing playing",
            artist = current?.artist ?: "",
            appName = current?.appName ?: "",
            isPlaying = current?.state == "playing",
            systemVolume = media.systemVolume,
            muted = media.muted,
            positionMs = current?.positionMs ?: 0L,
            durationMs = current?.durationMs ?: 0L,
            stateUpdatedAtMs = System.currentTimeMillis(),
            activePresentationApp = pres.activeApp ?: "",
            activePresentationTitle = pres.activeTitle ?: "",
            currentSlide = pres.currentSlide,
            totalSlides = pres.totalSlides,
            inSlideshow = pres.inSlideshow == true,
            artworkBase64 = buildWearArtworkBase64(current?.artworkBase64)
        )
        val bytes = MacMediaJson.encodeToString(WearCompactState.serializer(), compact).encodeToByteArray()
        runCatching {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            val msgClient = Wearable.getMessageClient(context)
            nodes.forEach { node ->
                msgClient.sendMessage(node.id, WearPaths.STATE_UPDATE, bytes).await()
            }
        }
    }

    private fun buildWearArtworkBase64(sourceBase64: String?): String? {
        if (sourceBase64.isNullOrBlank()) {
            lastArtworkSource = null
            lastWearArtwork = null
            return null
        }
        if (sourceBase64 == lastArtworkSource) {
            return lastWearArtwork
        }
        val result = runCatching {
            val rawBytes = Base64.decode(sourceBase64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@runCatching null
            val side = minOf(bmp.width, bmp.height)
            val xOffset = (bmp.width - side) / 2
            val yOffset = (bmp.height - side) / 2
            val cropped = Bitmap.createBitmap(bmp, xOffset, yOffset, side, side)
            val scaled = Bitmap.createScaledBitmap(cropped, 160, 160, true)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 55, out)
            if (scaled !== cropped) scaled.recycle()
            if (cropped !== bmp) cropped.recycle()
            bmp.recycle()
            val bytes = out.toByteArray()
            if (bytes.size <= 28_000) Base64.encodeToString(bytes, Base64.NO_WRAP) else null
        }.getOrNull()
        lastArtworkSource = sourceBase64
        lastWearArtwork = result
        return result
    }
}
