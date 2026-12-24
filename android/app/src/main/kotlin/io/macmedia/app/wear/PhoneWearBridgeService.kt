package io.macmedia.app.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import io.macmedia.app.MacMediaApplication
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
            WearPaths.COMMAND_MEDIA -> repo.sendMediaAction(payload)
            WearPaths.COMMAND_PRESENTATION -> repo.sendPresentationAction(payload)
            WearPaths.COMMAND_REFRESH -> {
                repo.sendMediaAction("REFRESH")
                scope.launch { repo.pushStateToWatch() }
            }
        }
    }
}
