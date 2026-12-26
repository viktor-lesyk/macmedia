package io.macmedia.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import java.util.UUID

object ProtocolConstants {
    const val VERSION = 1
    const val BONJOUR_SERVICE_TYPE = "_macmedia._tcp."
    const val DEFAULT_WS_PORT = 8787
    const val DEFAULT_HTTP_PORT = 8788
    const val DEFAULT_WSS_PORT = 8789
}

val MacMediaJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

@Serializable
data class ProtocolErrorBody(
    val code: String,
    val message: String,
    val retryable: Boolean = false,
    val hint: String? = null
)

@Serializable
data class Envelope(
    val v: Int = ProtocolConstants.VERSION,
    val id: String = UUID.randomUUID().toString(),
    val kind: String,
    val type: String,
    val ts: Long = System.currentTimeMillis(),
    val replyTo: String? = null,
    val status: String? = null,
    val payload: JsonObject? = null,
    val error: ProtocolErrorBody? = null
)

@Serializable
data class MediaSourceState(
    val id: String,
    val adapterId: String = "",
    val appName: String = "Media",
    val bundleId: String? = null,
    val tabUrl: String? = null,
    val title: String = "Nothing playing",
    val artist: String? = null,
    val album: String? = null,
    val artworkBase64: String? = null,
    val artworkMimeType: String? = null,
    val state: String = "stopped",
    val positionMs: Long? = null,
    val durationMs: Long? = null,
    val capabilities: List<String> = emptyList()
)

@Serializable
data class MediaStatePayload(
    val activeSourceId: String? = null,
    val selectedSourceId: String? = null,
    val systemVolume: Int = 50,
    val muted: Boolean = false,
    val sources: List<MediaSourceState> = emptyList()
) {
    fun currentSource(): MediaSourceState? {
        val target = selectedSourceId ?: activeSourceId
        return sources.firstOrNull { it.id == target } ?: sources.firstOrNull()
    }
}

@Serializable
data class PresentationStatePayload(
    val activeApp: String? = null,
    val activeTitle: String? = null,
    val adapterId: String = "generic",
    val inSlideshow: Boolean? = null,
    val currentSlide: Int? = null,
    val totalSlides: Int? = null,
    val notes: String? = null,
    val notesStatus: String? = null,
    val previewBase64: String? = null,
    val nextPreviewBase64: String? = null,
    val previewStatus: String? = null,
    val capabilities: List<String> = emptyList()
)

@Serializable
data class PairSuccessPayload(
    val deviceId: String,
    val token: String,
    val serverName: String,
    val serverVersion: String = "0.1.0-mvp",
    val protocolVersion: Int = 1
)

@Serializable
data class MediaCommandPayload(
    val action: String,
    val sourceId: String? = null,
    val positionMs: Long? = null,
    val deltaMs: Long? = null,
    val volume: Int? = null
)

@Serializable
data class PresentationCommandPayload(
    val action: String,
    val adapterId: String? = null,
    val slideNumber: Int? = null,
    val includePreview: Boolean? = null
)

@Serializable
data class SystemCommandPayload(
    val action: String,
    val volume: Int? = null,
    val key: String? = null,
    val dx: Double? = null,
    val dy: Double? = null,
    val modifiers: List<String> = emptyList()
)

object EnvelopeFactory {
    fun hello(clientName: String, clientType: String = "android", appVersion: String = "0.1.0"): Envelope =
        Envelope(
            kind = "command",
            type = "auth.hello",
            payload = buildJsonObject {
                put("protocolVersions", MacMediaJson.encodeToJsonElement(listOf(ProtocolConstants.VERSION)))
                put("clientName", MacMediaJson.encodeToJsonElement(clientName))
                put("clientType", MacMediaJson.encodeToJsonElement(clientType))
                put("appVersion", MacMediaJson.encodeToJsonElement(appVersion))
            }
        )

    fun pair(code: String, deviceName: String, deviceType: String = "android"): Envelope =
        Envelope(
            kind = "command",
            type = "auth.pair",
            payload = buildJsonObject {
                put("code", MacMediaJson.encodeToJsonElement(code.trim()))
                put("deviceName", MacMediaJson.encodeToJsonElement(deviceName))
                put("deviceType", MacMediaJson.encodeToJsonElement(deviceType))
            }
        )

    fun authenticate(token: String, deviceName: String): Envelope =
        Envelope(
            kind = "command",
            type = "auth.authenticate",
            payload = buildJsonObject {
                put("token", MacMediaJson.encodeToJsonElement(token))
                put("deviceName", MacMediaJson.encodeToJsonElement(deviceName))
            }
        )

    fun mediaCommand(payload: MediaCommandPayload): Envelope =
        Envelope(
            kind = "command",
            type = "media.command",
            payload = MacMediaJson.encodeToJsonElement(payload).jsonObject
        )

    fun presentationCommand(payload: PresentationCommandPayload): Envelope =
        Envelope(
            kind = "command",
            type = "presentation.command",
            payload = MacMediaJson.encodeToJsonElement(payload).jsonObject
        )

    fun systemCommand(payload: SystemCommandPayload): Envelope =
        Envelope(
            kind = "command",
            type = "system.command",
            payload = MacMediaJson.encodeToJsonElement(payload).jsonObject
        )

    fun ping(): Envelope =
        Envelope(kind = "heartbeat", type = "system.ping", payload = JsonObject(emptyMap()))
}
