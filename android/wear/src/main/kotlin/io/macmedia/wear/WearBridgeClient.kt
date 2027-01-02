package io.macmedia.wear

import android.content.Context
import android.os.SystemClock
import com.google.android.gms.wearable.Wearable
import io.macmedia.protocol.WearCommandCodec
import io.macmedia.protocol.WearCompactState
import io.macmedia.protocol.WearPaths
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

object WearStateStore {
    private val _state = MutableStateFlow(WearCompactState())
    val state: StateFlow<WearCompactState> = _state.asStateFlow()

    fun update(next: WearCompactState) {
        _state.value = next
    }
}

class WearBridgeClient(private val context: Context) {
    @Volatile
    private var cachedNodeIds: List<String> = emptyList()
    @Volatile
    private var cachedNodesAtElapsedMs: Long = 0L

    private suspend fun connectedNodeIds(forceRefresh: Boolean = false): List<String> {
        val now = SystemClock.elapsedRealtime()
        val cached = cachedNodeIds
        if (!forceRefresh && cached.isNotEmpty() && now - cachedNodesAtElapsedMs < 5_000L) {
            return cached
        }
        val fresh = runCatching {
            Wearable.getNodeClient(context).connectedNodes.await().map { it.id }
        }.getOrDefault(emptyList())
        cachedNodeIds = fresh
        cachedNodesAtElapsedMs = now
        return fresh
    }

    suspend fun sendCommand(path: String, action: String) {
        val bytes = action.encodeToByteArray()
        val client = Wearable.getMessageClient(context)
        var nodes = connectedNodeIds()
        if (nodes.isEmpty()) {
            nodes = connectedNodeIds(forceRefresh = true)
        }
        var sentAny = false
        nodes.forEach { nodeId ->
            if (runCatching { client.sendMessage(nodeId, path, bytes).await() }.isSuccess) {
                sentAny = true
            }
        }
        if (!sentAny && nodes.isNotEmpty()) {
            connectedNodeIds(forceRefresh = true).forEach { nodeId ->
                runCatching { client.sendMessage(nodeId, path, bytes).await() }
            }
        }
    }

    suspend fun sendMediaCommand(action: String, value: Long? = null) =
        sendCommand(WearPaths.COMMAND_MEDIA, WearCommandCodec.encode(action, value))

    suspend fun sendPresentationCommand(action: String) =
        sendCommand(WearPaths.COMMAND_PRESENTATION, action)

    suspend fun sendCursorMove(dx: Int, dy: Int) =
        sendCommand(WearPaths.COMMAND_SYSTEM, WearCommandCodec.encodeCursorMove(dx, dy))

    suspend fun requestRefresh() = sendCommand(WearPaths.COMMAND_REFRESH, "REFRESH")
}
