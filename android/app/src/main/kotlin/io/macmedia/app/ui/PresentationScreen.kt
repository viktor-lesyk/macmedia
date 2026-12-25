package io.macmedia.app.ui

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Base64
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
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
import androidx.compose.runtime.mutableLongStateOf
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
    var showPreview by rememberSaveable { mutableStateOf(true) }
    var notesPreference by rememberSaveable { mutableIntStateOf(0) } // 0 = auto, 1 = force show, -1 = force hide
    var showButtons by rememberSaveable { mutableStateOf(true) }
    var showPointer by rememberSaveable { mutableStateOf(false) }
    var screenBlacked by rememberSaveable { mutableStateOf(false) }
    var laserActive by rememberSaveable { mutableStateOf(false) }
    var slideDirection by remember { mutableIntStateOf(1) } // +1 next, -1 prev
    var dragAccum by remember { mutableFloatStateOf(0f) }
    var lastPointerSendMs by remember { mutableLongStateOf(0L) }
    var pendingDx by remember { mutableFloatStateOf(0f) }
    var pendingDy by remember { mutableFloatStateOf(0f) }

    val hasNotes = !pres.notes.isNullOrBlank()
    val effectiveShowNotes = when (notesPreference) {
        1 -> true
        -1 -> false
        else -> hasNotes // Auto-hide notes when the deck/slide has none so preview & buttons expand!
    }

    val nextPreviewBitmap = remember(pres.nextPreviewBase64) {
        decodeBase64Bitmap(pres.nextPreviewBase64)
    }

    // Keep phone screen awake while presenting.
    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(showPreview) {
        repository.sendPresentationAction("REFRESH", includePreview = showPreview)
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
        slideDirection = 1
        hapticPulse(true)
        repository.sendPresentationAction("NEXT_SLIDE", includePreview = showPreview)
    }
    val triggerPrev = {
        slideDirection = -1
        hapticPulse(false)
        repository.sendPresentationAction("PREV_SLIDE", includePreview = showPreview)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // COMPACT ICON-DRIVEN HEADER: App/Slide + Start/Stop + Eye (Black screen) + Timer + Refresh
        Surface(
            shape = RoundedCornerShape(12.dp),
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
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

                // Start slideshow / Stop slideshow icons
                IconButton(onClick = {
                    hapticPulse(false)
                    repository.sendPresentationAction(if (pres.inSlideshow == true) "END" else "START", includePreview = showPreview)
                }) {
                    Icon(
                        imageVector = if (pres.inSlideshow == true) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = if (pres.inSlideshow == true) "End presentation" else "Start presentation"
                    )
                }

                // Temporarily blank/hide slide content (Eye open/closed)
                IconToggleButton(
                    checked = screenBlacked,
                    onCheckedChange = {
                        screenBlacked = it
                        hapticPulse(false)
                        repository.sendPresentationAction("BLACK_SCREEN", includePreview = showPreview)
                    }
                ) {
                    Icon(
                        imageVector = if (screenBlacked) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = "Hide or show screen"
                    )
                }

                FilledTonalButton(
                    onClick = { timerRunning = !timerRunning },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(
                        text = "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            elapsedSec >= 1800 -> MaterialTheme.colorScheme.error
                            timerRunning -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                }

                IconButton(onClick = { repository.sendPresentationAction("REFRESH", includePreview = showPreview) }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                }
            }
        }

        // SECTION TOGGLES: Show/hide Preview, Notes, Buttons, and Pointer dynamically.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = showPreview,
                onClick = { showPreview = !showPreview },
                label = { Text("Preview", fontSize = 11.sp) }
            )
            FilterChip(
                selected = effectiveShowNotes,
                onClick = {
                    notesPreference = if (effectiveShowNotes) -1 else 1
                },
                label = { Text(if (hasNotes) "Notes" else "Notes (0)", fontSize = 11.sp) }
            )
            FilterChip(
                selected = showButtons,
                onClick = { showButtons = !showButtons },
                label = { Text("Buttons", fontSize = 11.sp) }
            )
            FilterChip(
                selected = showPointer,
                onClick = { showPointer = !showPointer },
                label = { Text("Pointer", fontSize = 11.sp) }
            )
        }

        // DYNAMIC EQUAL-WEIGHT SECTIONS (~30% / 30% / 30% when all 3 are shown; expand automatically when hidden!)

        // 1. PREVIEW SECTION (with smooth directional slide transition + optional Next thumbnail slot)
        if (showPreview) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(if (nextPreviewBitmap != null) 0.68f else 1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = pres.previewBase64,
                            transitionSpec = {
                                val enterSlide = slideInHorizontally(tween(220)) { w -> if (slideDirection >= 0) w / 4 else -w / 4 }
                                val exitSlide = slideOutHorizontally(tween(220)) { w -> if (slideDirection >= 0) -w / 4 else w / 4 }
                                (enterSlide + fadeIn(tween(220))) togetherWith (exitSlide + fadeOut(tween(180)))
                            },
                            label = "slidePreviewAnim"
                        ) { b64 ->
                            val bmp = remember(b64) { decodeBase64Bitmap(b64) }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "Current slide preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            } else {
                                Text(
                                    text = pres.previewStatus ?: "Loading slide preview...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }

                    if (nextPreviewBitmap != null) {
                        Column(
                            modifier = Modifier
                                .weight(0.32f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("Next", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Image(
                                bitmap = nextPreviewBitmap,
                                contentDescription = "Next slide preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        }
                    }
                }
            }
        }

        // 2. NOTES SECTION (auto-hidden when empty unless user taps Notes chip)
        if (effectiveShowNotes) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Speaker Notes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row {
                            if (elapsedSec > 0) {
                                TextButton(onClick = { timerRunning = false; elapsedSec = 0 }) {
                                    Text("Reset", fontSize = 11.sp)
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
                        Text(
                            text = body ?: (pres.notesStatus ?: "No speaker notes available."),
                            fontSize = if (body != null) notesFontSp.sp else 14.sp,
                            lineHeight = if (body != null) (notesFontSp * 1.38f).sp else 19.sp,
                            color = if (body != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 3. OPTIONAL VIRTUAL POINTER / TRACKPAD (zero drift!)
        if (showPointer) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.9f)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.height(16.dp))
                            Text("Drag to move pointer · tap to click", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = {
                                laserActive = !laserActive
                                hapticPulse(false)
                                repository.sendPresentationAction("TOGGLE_LASER", includePreview = false)
                            },
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(if (laserActive) "Laser ON" else "Laser", fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    hapticPulse(false)
                                    repository.sendSystemAction("LEFT_CLICK")
                                }
                            }
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragEnd = {
                                        if (pendingDx != 0f || pendingDy != 0f) {
                                            repository.sendSystemAction("MOVE_CURSOR", dx = pendingDx.toDouble(), dy = pendingDy.toDouble())
                                            pendingDx = 0f
                                            pendingDy = 0f
                                        }
                                    }
                                ) { change, dragAmount ->
                                    change.consume()
                                    pendingDx += dragAmount.x * 1.45f
                                    pendingDy += dragAmount.y * 1.45f
                                    val now = SystemClock.elapsedRealtime()
                                    if (now - lastPointerSendMs >= 25L) {
                                        lastPointerSendMs = now
                                        repository.sendSystemAction("MOVE_CURSOR", dx = pendingDx.toDouble(), dy = pendingDy.toDouble())
                                        pendingDx = 0f
                                        pendingDy = 0f
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Touchpad",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }

        // 4. PREV / NEXT BUTTONS (equal weight ~30% when all 3 shown; expands when Preview/Notes hidden!)
        if (showButtons) {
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
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(0.34f)
                        .fillMaxHeight()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Previous slide")
                        Spacer(Modifier.height(6.dp))
                        Text("Prev", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
                Button(
                    onClick = triggerNext,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(0.66f)
                        .fillMaxHeight()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Default.ArrowForward, contentDescription = "Next slide")
                        Spacer(Modifier.height(8.dp))
                        Text("NEXT", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                        if (saved.volumeKeysForSlides) {
                            Text(
                                "swipe · volume keys",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun decodeBase64Bitmap(base64: String?) =
    if (base64.isNullOrBlank()) null
    else runCatching {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()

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
