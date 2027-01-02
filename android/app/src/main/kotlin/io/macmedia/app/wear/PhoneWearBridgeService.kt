package io.macmedia.app.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import io.macmedia.app.MacMediaApplication
import io.macmedia.protocol.WearCommandCodec
import io.macmedia.protocol.WearPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Relays commands from the dedicated Wear OS app (Mode B) to the connected MacBook.
 */
class PhoneWearBridgeService : WearableListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val repo = (application as MacMediaApplication).repository
        val payload = messageEvent.data.decodeToString()
        when (messageEvent.path) {
            WearPaths.COMMAND_MEDIA -> {
                val (action, arg) = WearCommandCodec.parse(payload)
                when (action) {
                    "SEEK_FORWARD" -> repo.sendMediaAction("SEEK_FORWARD", deltaMs = arg ?: 10_000L)
                    "SEEK_BACKWARD" -> repo.sendMediaAction("SEEK_BACKWARD", deltaMs = arg ?: 10_000L)
                    "SEEK_TO" -> if (arg != null) repo.sendMediaAction("SEEK_TO", positionMs = arg)
                    "SET_VOLUME" -> if (arg != null) repo.sendMediaAction("SET_VOLUME", volume = arg.toInt())
                    else -> repo.sendMediaAction(action)
                }
            }
            WearPaths.COMMAND_PRESENTATION -> repo.sendPresentationAction(payload)
            WearPaths.COMMAND_SYSTEM -> {
                val cursor = WearCommandCodec.parseCursorMove(payload)
                if (cursor != null) {
                    repo.sendSystemAction("MOVE_CURSOR", dx = cursor.first.toDouble(), dy = cursor.second.toDouble())
                } else {
                    val (action, _) = WearCommandCodec.parse(payload)
                    repo.sendSystemAction(action)
                }
            }
            WearPaths.COMMAND_REFRESH -> {
                repo.sendMediaAction("REFRESH")
                repo.sendPresentationAction("REFRESH", includePreview = false)
                scope.launch { repo.pushStateToWatch() }
            }
        }
    }
}
