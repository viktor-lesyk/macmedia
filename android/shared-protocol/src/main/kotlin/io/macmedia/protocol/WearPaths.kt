package io.macmedia.protocol

import kotlinx.serialization.Serializable

object WearPaths {
    const val COMMAND_MEDIA = "/macmedia/cmd/media"
    const val COMMAND_PRESENTATION = "/macmedia/cmd/presentation"
    const val COMMAND_SYSTEM = "/macmedia/cmd/system"
    const val COMMAND_REFRESH = "/macmedia/cmd/refresh"
    const val STATE_UPDATE = "/macmedia/state"
}

object WearCommandCodec {
    fun encode(action: String, value: Long? = null): String =
        if (value != null) "$action:$value" else action

    fun parse(raw: String): Pair<String, Long?> {
        val idx = raw.indexOf(':')
        return if (idx > 0) {
            raw.substring(0, idx) to raw.substring(idx + 1).toLongOrNull()
        } else {
            raw to null
        }
    }

    fun encodeCursorMove(dx: Int, dy: Int): String = "MOVE_CURSOR:$dx,$dy"

    fun parseCursorMove(raw: String): Pair<Int, Int>? {
        val prefix = "MOVE_CURSOR:"
        if (!raw.startsWith(prefix)) return null
        val parts = raw.removePrefix(prefix).split(',')
        if (parts.size != 2) return null
        val dx = parts[0].trim().toIntOrNull() ?: return null
        val dy = parts[1].trim().toIntOrNull() ?: return null
        return dx to dy
    }
}

@Serializable
data class WearCompactState(
    val connected: Boolean = false,
    val serverName: String = "Mac",
    val title: String = "Nothing playing",
    val artist: String = "",
    val appName: String = "",
    val isPlaying: Boolean = false,
    val systemVolume: Int = 50,
    val muted: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val stateUpdatedAtMs: Long = 0L,
    val activePresentationApp: String = "",
    val activePresentationTitle: String = "",
    val currentSlide: Int? = null,
    val totalSlides: Int? = null,
    val inSlideshow: Boolean = false,
    val artworkBase64: String? = null
)
