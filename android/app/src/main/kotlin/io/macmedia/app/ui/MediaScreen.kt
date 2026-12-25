package io.macmedia.app.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Card
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import android.os.SystemClock
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.macmedia.app.data.RemoteRepository

@Composable
fun MediaScreen(repository: RemoteRepository) {
    val state by repository.mediaState.collectAsState()
    val saved by repository.saved.collectAsState()
    val haptics = LocalHapticFeedback.current
    val current = state.currentSource()

    var draggingSeek by remember { mutableStateOf(false) }
    var seekDraft by remember { mutableFloatStateOf(0f) }

    var draggingVolume by remember { mutableStateOf(false) }
    var volumeDraft by remember { mutableFloatStateOf(state.systemVolume.toFloat()) }
    var lastVolumeSendMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(state.systemVolume, draggingVolume) {
        if (!draggingVolume) {
            volumeDraft = state.systemVolume.toFloat()
        }
    }

    val artworkBitmap = remember(current?.artworkBase64) {
        val raw = current?.artworkBase64 ?: return@remember null
        runCatching {
            val bytes = Base64.decode(raw, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    val bump = {
        if (saved.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (artworkBitmap != null) {
                    Image(
                        bitmap = artworkBitmap,
                        contentDescription = "Track artwork",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(160.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(120.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(48.dp))
                    }
                }

                Text(
                    text = current?.title ?: "Nothing playing",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(current?.artist, current?.appName)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                        .ifBlank { "Open YouTube in Chrome on your Mac" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val duration = (current?.durationMs ?: 0L).coerceAtLeast(0L)
                val position = (current?.positionMs ?: 0L).coerceAtLeast(0L)
                if (duration > 0L) {
                    Slider(
                        value = if (draggingSeek) seekDraft else position.toFloat().coerceIn(0f, duration.toFloat()),
                        onValueChange = {
                            draggingSeek = true
                            seekDraft = it
                        },
                        onValueChangeFinished = {
                            draggingSeek = false
                            repository.sendMediaAction("SEEK_TO", positionMs = seekDraft.toLong())
                        },
                        valueRange = 0f..duration.toFloat(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatMs(if (draggingSeek) seekDraft.toLong() else position), style = MaterialTheme.typography.labelSmall)
                        Text(formatMs(duration), style = MaterialTheme.typography.labelSmall)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(onClick = { bump(); repository.sendMediaAction("PREVIOUS_TRACK") }) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Previous")
                    }
                    FilledTonalIconButton(onClick = { bump(); repository.sendMediaAction("SEEK_BACKWARD", deltaMs = 10_000L) }) {
                        Icon(Icons.Default.Replay10, contentDescription = "Back 10s")
                    }
                    FilledIconButton(
                        onClick = { bump(); repository.sendMediaAction("PLAY_PAUSE") },
                        modifier = Modifier.size(68.dp),
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = if (current?.state == "playing") Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play or pause",
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    FilledTonalIconButton(onClick = { bump(); repository.sendMediaAction("SEEK_FORWARD", deltaMs = 10_000L) }) {
                        Icon(Icons.Default.Forward10, contentDescription = "Forward 10s")
                    }
                    FilledTonalIconButton(onClick = { bump(); repository.sendMediaAction("NEXT_TRACK") }) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Next")
                    }
                }
            }
        }

        // System volume
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val displayedVolume = if (draggingVolume) volumeDraft else state.systemVolume.toFloat()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mac Volume", style = MaterialTheme.typography.titleSmall)
                    Text("${displayedVolume.toInt()}%", style = MaterialTheme.typography.labelMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { bump(); repository.sendMediaAction("TOGGLE_MUTE") }) {
                        Icon(
                            if (state.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = "Mute"
                        )
                    }
                    Slider(
                        value = displayedVolume.coerceIn(0f, 100f),
                        onValueChange = { next ->
                            draggingVolume = true
                            volumeDraft = next
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastVolumeSendMs >= 60L) {
                                lastVolumeSendMs = now
                                repository.sendMediaAction("SET_VOLUME", volume = next.toInt())
                            }
                        },
                        onValueChangeFinished = {
                            val target = volumeDraft.toInt().coerceIn(0, 100)
                            lastVolumeSendMs = SystemClock.elapsedRealtime()
                            repository.sendMediaAction("SET_VOLUME", volume = target)
                            draggingVolume = false
                        },
                        valueRange = 0f..100f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Source switcher
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Media Sources", style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { repository.sendMediaAction("REFRESH") }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh sources")
                    }
                }
                if (state.sources.isEmpty()) {
                    Text("No active media players detected.", style = MaterialTheme.typography.bodySmall)
                } else {
                    state.sources.forEach { src ->
                        FilterChip(
                            selected = src.id == current?.id,
                            onClick = {
                                bump()
                                repository.sendMediaAction("SELECT_SOURCE", sourceId = src.id)
                            },
                            label = {
                                Text(
                                    "${src.appName}: ${src.title}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
