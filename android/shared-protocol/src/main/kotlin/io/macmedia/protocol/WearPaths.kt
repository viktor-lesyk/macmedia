package io.macmedia.protocol

import kotlinx.serialization.Serializable

object WearPaths {
    const val COMMAND_MEDIA = "/macmedia/cmd/media"
    const val COMMAND_PRESENTATION = "/macmedia/cmd/presentation"
    const val COMMAND_REFRESH = "/macmedia/cmd/refresh"
    const val STATE_UPDATE = "/macmedia/state"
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
    val activePresentationApp: String = ""
)
