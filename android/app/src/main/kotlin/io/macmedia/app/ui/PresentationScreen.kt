package io.macmedia.app.ui

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Base64
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.macmedia.app.data.RemoteRepository
import kotlinx.coroutines.delay

@Composable
fun PresentationScreen(repository: RemoteRepository) {
    val pres by repository.presentationState.collectAsState()
    val saved by repository.saved.collectAsState()
    val context = LocalContext.current

    var timerRunning by rememberSaveable { mutableStateOf(false) }
    var elapsedSec by rememberSaveable { mutableIntStateOf(0) }
    var notesFontSp by rememberSaveable { mutableFloatStateOf(18f) }
    var previewEnabled by rememberSaveable { mutableStateOf(false) }
    var dragAccum by remember { mutableFloatStateOf(0f) }

    val previewBitmap = remember(pres.previewBase64) {
        val raw = pres.previewBase64 ?: return@remember null
        runCatching {
            val bytes = Base64.decode(raw, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    // Keep phone screen awake while presenting so notes, preview & buttons stay ready.
    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(previewEnabled) {
        repository.sendPresentationAction("REFRESH", includePreview = previewEnabled)
    }

    LaunchedEffect(timerRunning) {
        while (timerRunning) {
            delay(1000L)
            elapsedSec += 1
        }
    }

    val hapticPulse: (Boolean) -> Unit = { strong ->
        if (saved.hapticsEnabled) {
            performDistinctHaptic(context, strong = strong)
        }
    }

    val triggerNext = {
        hapticPulse(true)
        repository.sendPresentationAction("NEXT_SLIDE", includePreview = previewEnabled)
    }
    val triggerPrev = {
        hapticPulse(false)
        repository.sendPresentationAction("PREV_SLIDE", includePreview = previewEnabled)
    }

    // True 50/50 vertical split: top half = confidence monitor (slide counter + preview + notes),
    // bottom half = massive eyes-free Next / Prev buttons + swipe zone.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // TOP 50%: Confidence monitor
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pres.activeApp ?: "Presentation",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val slideLabel = when {
                            pres.currentSlide != null && pres.totalSlides != null -> "Slide ${pres.currentSlide} / ${pres.totalSlides}"
                            pres.currentSlide != null -> "Slide ${pres.currentSlide}"
                            else -> pres.activeTitle ?: pres.adapterId
                        }
                        Text(
                            text = slideLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilterChip(
                        selected = previewEnabled,
                        onClick = { previewEnabled = !previewEnabled },
                        label = { Text("Preview", fontSize = 11.sp) }
                    )
                    FilledTonalButton(
                        onClick = { timerRunning = !timerRunning },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text(
                            text = "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                elapsedSec >= 1800 -> MaterialTheme.colorScheme.error
                                timerRunning -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSecondaryContainer
                            }
                        )
                    }
                    IconButton(onClick = { repository.sendPresentationAction("REFRESH", includePreview = previewEnabled) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh notes & slide")
                    }
                }
            }

            if (previewEnabled) {
                if (previewBitmap != null) {
                    Image(
                        bitmap = previewBitmap,
                        contentDescription = "Current slide preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.55f)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = pres.previewStatus ?: "Loading slide preview...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (previewEnabled && previewBitmap != null) 0.45f else 1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Notes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row {
                            if (elapsedSec > 0) {
                                TextButton(onClick = { timerRunning = false; elapsedSec = 0 }) {
                                    Text("Reset 0:00", fontSize = 11.sp)
                                }
                            }
                            TextButton(onClick = { notesFontSp = (notesFontSp - 2f).coerceAtLeast(13f) }) { Text("A-") }
                            TextButton(onClick = { notesFontSp = (notesFontSp + 2f).coerceAtMost(32f) }) { Text("A+") }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        val body = pres.notes?.takeIf { it.isNotBlank() }
                        if (body != null) {
                            Text(
                                text = body,
                                fontSize = notesFontSp.sp,
                                lineHeight = (notesFontSp * 1.38f).sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Text(
                                text = pres.notesStatus ?: "No speaker notes available.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Compact secondary controls separated above the giant buttons.
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = { hapticPulse(false); repository.sendPresentationAction("START", includePreview = previewEnabled) },
                    modifier = Modifier.weight(1f).height(38.dp)
                ) { Text("Start", fontSize = 12.sp, maxLines = 1) }
                OutlinedButton(
                    onClick = { hapticPulse(false); repository.sendPresentationAction("BLACK_SCREEN", includePreview = previewEnabled) },
                    modifier = Modifier.weight(1f).height(38.dp)
                ) { Text("Black", fontSize = 12.sp, maxLines = 1) }
                OutlinedButton(
                    onClick = { hapticPulse(false); repository.sendPresentationAction("WHITE_SCREEN", includePreview = previewEnabled) },
                    modifier = Modifier.weight(1f).height(38.dp)
                ) { Text("White", fontSize = 12.sp, maxLines = 1) }
                OutlinedButton(
                    onClick = { hapticPulse(false); repository.sendPresentationAction("END", includePreview = previewEnabled) },
                    modifier = Modifier.weight(1f).height(38.dp)
                ) { Text("End", fontSize = 12.sp, maxLines = 1) }
            }
        }

        // BOTTOM 50%: Massive eyes-free thumb buttons + horizontal swipe!
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                        onDragEnd = {
                            if (dragAccum <= -80f) {
                                triggerNext()
                            } else if (dragAccum >= 80f) {
                                triggerPrev()
                            }
                            dragAccum = 0f
                        }
                    )
                },
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = triggerPrev,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier
                    .weight(0.34f)
                    .fillMaxHeight()
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Previous slide")
                    Spacer(Modifier.height(8.dp))
                    Text("Prev", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            Button(
                onClick = triggerNext,
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(0.66f)
                    .fillMaxHeight()
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Default.ArrowForward, contentDescription = "Next slide")
                    Spacer(Modifier.height(10.dp))
                    Text("NEXT", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    if (saved.volumeKeysForSlides) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "swipe · volume keys",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                        )
                    }
                }
            }
        }
    }
}

private fun performDistinctHaptic(context: Context, strong: Boolean) {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        mgr?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    } ?: return

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect = if (strong) {
            VibrationEffect.createOneShot(38L, 210)
        } else {
            VibrationEffect.createWaveform(longArrayOf(0L, 18L, 45L, 18L), intArrayOf(0, 120, 0, 120), -1)
        }
        vibrator.vibrate(effect)
    } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(if (strong) 40L else 20L)
    }
}
