package io.macmedia.wear

import android.content.Context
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
    suspend fun sendCommand(path: String, action: String) {
        runCatching {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            val client = Wearable.getMessageClient(context)
            val bytes = action.encodeToByteArray()
            nodes.forEach { node ->
                client.sendMessage(node.id, path, bytes).await()
            }
        }
    }

    suspend fun sendMediaCommand(action: String, value: Long? = null) =
        sendCommand(WearPaths.COMMAND_MEDIA, WearCommandCodec.encode(action, value))

    suspend fun requestRefresh() = sendCommand(WearPaths.COMMAND_REFRESH, "REFRESH")
}
