package io.macmedia.app.data

import android.os.Build
import io.macmedia.protocol.Envelope
import io.macmedia.protocol.EnvelopeFactory
import io.macmedia.protocol.MacMediaJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    PAIR_REQUIRED,
    AUTHENTICATED
}

class MacWebSocketClient(
    private val scope: CoroutineScope
) {
    private val okHttp = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var socket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var currentHost: String? = null
    private var currentPort: Int = 8787
    private var authToken: String? = null
    private var pendingPairCode: String? = null
    private var manualDisconnect = false
    private var backoffMs = 800L

    private val _status = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _incoming = MutableSharedFlow<Envelope>(extraBufferCapacity = 64)
    val incoming: SharedFlow<Envelope> = _incoming.asSharedFlow()

    private val deviceLabel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

    fun connectWithToken(host: String, port: Int, token: String) {
        currentHost = host
        currentPort = port
        authToken = token
        pendingPairCode = null
        manualDisconnect = false
        backoffMs = 800L
        openSocket()
    }

    fun connectAndPair(host: String, port: Int, code: String) {
        currentHost = host
        currentPort = port
        authToken = null
        pendingPairCode = code
        manualDisconnect = false
        backoffMs = 800L
        openSocket()
    }

    fun disconnect() {
        manualDisconnect = true
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        socket?.close(1000, "User disconnect")
        socket = null
        _status.value = ConnectionStatus.DISCONNECTED
    }

    fun send(envelope: Envelope): Boolean {
        val raw = MacMediaJson.encodeToString(Envelope.serializer(), envelope)
        return socket?.send(raw) ?: false
    }

    fun setAuthenticated(token: String?) {
        if (!token.isNullOrBlank()) {
            authToken = token
            pendingPairCode = null
        }
        _status.value = ConnectionStatus.AUTHENTICATED
    }

    fun markPairRequired() {
        authToken = null
        _status.value = ConnectionStatus.PAIR_REQUIRED
    }

    private fun openSocket() {
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        socket?.cancel()

        val host = currentHost ?: return
        _status.value = ConnectionStatus.CONNECTING

        val request = Request.Builder()
            .url("ws://$host:$currentPort")
            .build()

        socket = okHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                backoffMs = 800L
                send(EnvelopeFactory.hello(clientName = deviceLabel, clientType = "android"))
                val code = pendingPairCode
                val token = authToken
                when {
                    !code.isNullOrBlank() -> send(EnvelopeFactory.pair(code, deviceLabel, "android"))
                    !token.isNullOrBlank() -> send(EnvelopeFactory.authenticate(token, deviceLabel))
                    else -> _status.value = ConnectionStatus.PAIR_REQUIRED
                }
                startHeartbeat()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { MacMediaJson.decodeFromString(Envelope.serializer(), text) }
                    .onSuccess { _incoming.tryEmit(it) }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                heartbeatJob?.cancel()
                if (!manualDisconnect) scheduleReconnect() else _status.value = ConnectionStatus.DISCONNECTED
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                heartbeatJob?.cancel()
                if (!manualDisconnect) scheduleReconnect() else _status.value = ConnectionStatus.DISCONNECTED
            }
        })
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(20_000L)
                send(EnvelopeFactory.ping())
            }
        }
    }

    private fun scheduleReconnect() {
        if (manualDisconnect || authToken.isNullOrBlank()) {
            _status.value = ConnectionStatus.DISCONNECTED
            return
        }
        _status.value = ConnectionStatus.CONNECTING
        val wait = backoffMs
        backoffMs = (backoffMs * 3 / 2).coerceAtMost(8_000L)
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(wait)
            openSocket()
        }
    }
}
