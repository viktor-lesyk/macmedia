package io.macmedia.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import io.macmedia.protocol.MacMediaJson
import io.macmedia.protocol.WearCompactState
import io.macmedia.protocol.WearPaths

class WearStateListenerService : WearableListenerService() {
    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path == WearPaths.STATE_UPDATE) {
            val json = messageEvent.data.decodeToString()
            runCatching {
                MacMediaJson.decodeFromString(WearCompactState.serializer(), json)
            }.onSuccess {
                WearStateStore.update(it)
            }
        }
    }
}
