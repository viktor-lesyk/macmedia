package io.macmedia.app.ui

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Base64
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconToggleButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import io.macmedia.app.data.RemoteRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
fun PresentationScreen(repository: RemoteRepository) {
    val pres by repository.presentationState.collectAsState()
    val saved by repository.saved.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var timerRunning by rememberSaveable { mutableStateOf(false) }
    var elapsedSec by rememberSaveable { mutableIntStateOf(0) }
    var notesFontSp by rememberSaveable { mutableFloatStateOf(18f) }
    var showPreview by rememberSaveable { mutableStateOf(true) }
    var notesPreference by rememberSaveable { mutableIntStateOf(0) } // 0 = auto, 1 = force show, -1 = force hide
    var showPointer by rememberSaveable { mutableStateOf(false) }
    var showButtons by rememberSaveable { mutableStateOf(true) }
    var screenBlacked by rememberSaveable { mutableStateOf(false) }
    var laserActive by rememberSaveable { mutableStateOf(false) }
    var localInSlideshow by rememberSaveable { mutableStateOf(false) }
    var pointerMode by rememberSaveable { mutableIntStateOf(0) } // 0 = touchpad, 1 = air mouse
    var airMouseHeld by remember { mutableStateOf(false) }
    var airMouseLocked by rememberSaveable { mutableStateOf(false) }
    var slideDirection by remember { mutableIntStateOf(1) } // +1 next, -1 prev
    var dragAccum by remember { mutableFloatStateOf(0f) }
    var previewDragAccum by remember { mutableFloatStateOf(0f) }
    var lastPointerSendMs by remember { mutableLongStateOf(0L) }
    var pendingDx by remember { mutableFloatStateOf(0f) }
    var pendingDy by remember { mutableFloatStateOf(0f) }

    // Keep optimistic slideshow toggle in sync with server updates.
    LaunchedEffect(pres.inSlideshow) {
        pres.inSlideshow?.let { localInSlideshow = it }
    }

    val hasNotes = !pres.notes.isNullOrBlank()
    val effectiveShowNotes = when (notesPreference) {
        1 -> true
        -1 -> false
        else -> hasNotes
    }

    // Keep last decoded preview so switching slides never flashes "Loading slide preview...".
    var stablePreviewB64 by remember { mutableStateOf<String?>(null) }
    var prevPreviewBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    var currentPreviewBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    val promoteProgress = remember { Animatable(1f) }
    val nextPreviewBitmap = remember(pres.nextPreviewBase64) { decodeBase64Bitmap(pres.nextPreviewBase64) }

    LaunchedEffect(pres.previewBase64) {
        val incoming = pres.previewBase64
        if (!incoming.isNullOrBlank() && incoming != stablePreviewB64) {
            val decoded = decodeBase64Bitmap(incoming)
            if (decoded != null) {
                prevPreviewBmp = currentPreviewBmp
                currentPreviewBmp = decoded
                stablePreviewB64 = incoming
                promoteProgress.snapTo(0f)
                promoteProgress.animateTo(1f, animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing))
            }
        }
    }

    val sensorManager = remember(context) { context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val hasGyro = remember(sensorManager) { sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null }
    val hasAccel = remember(sensorManager) { sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null }
    val airMouseActive = showPointer && pointerMode == 1 && (airMouseHeld || airMouseLocked)

    // Zero-permission gyroscope air mouse (fused with gravity for natural yaw flat or upright)
    // with automatic accelerometer tilt fallback if hardware gyroscope is absent.
    DisposableEffect(airMouseActive, hasGyro, hasAccel) {
        if (!airMouseActive || sensorManager == null || (!hasGyro && !hasAccel)) {
            return@DisposableEffect onDispose { }
        }
        val grav = floatArrayOf(0f, 0.7f, 0.7f)
        var baseAccel: FloatArray? = null
        var accDx = 0f
        var accDy = 0f
        var lastSend = SystemClock.elapsedRealtime()
        var lastGyroTsNs = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        val ax = event.values[0]
                        val ay = event.values[1]
                        val az = event.values[2]
                        val alpha = 0.85f
                        grav[0] = alpha * grav[0] + (1f - alpha) * ax
                        grav[1] = alpha * grav[1] + (1f - alpha) * ay
                        grav[2] = alpha * grav[2] + (1f - alpha) * az

                        if (!hasGyro) {
                            val base = baseAccel ?: floatArrayOf(ax, ay, az).also { baseAccel = it }
                            val rawX = -(ax - base[0])
                            val rawY = (ay - base[1])
                            if (abs(rawX) > 0.35f) accDx += rawX * 2.1f
                            if (abs(rawY) > 0.35f) accDy += rawY * 2.1f
                        }
                    }
                    Sensor.TYPE_GYROSCOPE -> {
                        val dt = if (lastGyroTsNs == 0L) 0.02f else ((event.timestamp - lastGyroTsNs) / 1_000_000_000f).coerceIn(0.005f, 0.08f)
                        lastGyroTsNs = event.timestamp
                        val wx = event.values[0]
                        val wy = event.values[1]
                        val wz = event.values[2]
                        val gNorm = sqrt(grav[0] * grav[0] + grav[1] * grav[1] + grav[2] * grav[2]).coerceAtLeast(1f)
                        val gx = grav[0] / gNorm
                        val gy = grav[1] / gNorm
                        val gz = grav[2] / gNorm
                        // Angular velocity around world-up drives horizontal aim regardless of phone pitch.
                        val yawRate = -(wx * gx + wy * gy + wz * gz)
                        val pitchRate = -wx
                        val gain = 980f
                        if (abs(yawRate) > 0.045f) accDx += yawRate * dt * gain
                        if (abs(pitchRate) > 0.045f) accDy += pitchRate * dt * gain
                    }
                }
                val now = SystemClock.elapsedRealtime()
                if (now - lastSend >= 25L && (abs(accDx) >= 1f || abs(accDy) >= 1f)) {
                    lastSend = now
                    val sendX = accDx.coerceIn(-65f, 65f)
                    val sendY = accDy.coerceIn(-65f, 65f)
                    accDx = 0f
                    accDy = 0f
                    repository.sendSystemAction("MOVE_CURSOR", dx = sendX.toDouble(), dy = sendY.toDouble())
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val gyroSensor = if (hasGyro) sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) else null
        val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        accelSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        gyroSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }

        onDispose {
            sensorManager.unregisterListener(listener)
        }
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
        // RECLAIMED TOP HEADER: Presentation title + BIG slide counter badge + roomy controls
        Surface(
            shape = RoundedCornerShape(14.dp),
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val primaryTitle = pres.activeTitle?.takeIf { it.isNotBlank() }
                            ?: pres.activeApp
                            ?: "Presentation"
                        Text(
                            text = primaryTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = pres.activeApp ?: pres.adapterId,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (pres.currentSlide != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = if (pres.totalSlides != null) "${pres.currentSlide} / ${pres.totalSlides}" else "#${pres.currentSlide}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledIconToggleButton(
                        checked = localInSlideshow,
                        onCheckedChange = { wantShow ->
                            localInSlideshow = wantShow
                            hapticPulse(false)
                            repository.sendPresentationAction(if (wantShow) "START" else "END", includePreview = showPreview)
                            scope.launch {
                                delay(700L)
                                repository.sendPresentationAction("REFRESH", includePreview = showPreview)
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (localInSlideshow) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = if (localInSlideshow) "End presentation" else "Start presentation",
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconToggleButton(
                        checked = screenBlacked,
                        onCheckedChange = {
                            screenBlacked = it
                            hapticPulse(false)
                            repository.sendPresentationAction("BLACK_SCREEN", includePreview = showPreview)
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (screenBlacked) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Hide or show screen",
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    FilledTonalButton(
                        onClick = { timerRunning = !timerRunning },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = if (timerRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (timerRunning) "Pause timer" else "Start timer",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                elapsedSec >= 1800 -> MaterialTheme.colorScheme.error
                                timerRunning -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSecondaryContainer
                            }
                        )
                    }

                    if (elapsedSec > 0) {
                        IconButton(
                            onClick = {
                                timerRunning = false
                                elapsedSec = 0
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = "Reset timer",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    IconButton(
                        onClick = { repository.sendPresentationAction("REFRESH", includePreview = showPreview) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // SECTION TOGGLES: Exact top-to-bottom order matching the sections below.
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
                selected = showPointer,
                onClick = { showPointer = !showPointer },
                label = { Text("Pointer", fontSize = 11.sp) }
            )
            FilterChip(
                selected = showButtons,
                onClick = { showButtons = !showButtons },
                label = { Text("Buttons", fontSize = 11.sp) }
            )
        }

        // 1. PREVIEW SECTION (big-left + small-right promotion carousel when nextPreviewBase64 exists)
        if (showPreview) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { previewDragAccum = 0f },
                            onHorizontalDrag = { _, dragAmount -> previewDragAccum += dragAmount },
                            onDragEnd = {
                                if (previewDragAccum <= -80f) {
                                    triggerNext()
                                } else if (previewDragAccum >= 80f) {
                                    triggerPrev()
                                }
                                previewDragAccum = 0f
                            }
                        )
                    }
            ) {
                if (nextPreviewBitmap != null && currentPreviewBmp != null) {
                    val density = LocalDensity.current
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp)
                    ) {
                        val gap = 8.dp
                        val mainWidth = (maxWidth - gap) * 0.70f
                        val nextWidth = (maxWidth - gap) * 0.30f
                        val fullHeight = maxHeight
                        val nextHeight = fullHeight * 0.62f
                        val nextTop = (fullHeight - nextHeight) / 2f
                        val p = promoteProgress.value

                        // Old current slide exits to the left and fades out when advancing.
                        val oldBmp = prevPreviewBmp
                        if (oldBmp != null && p < 0.999f) {
                            val exitShiftDp = if (slideDirection >= 0) -mainWidth * 0.35f * p else mainWidth * 0.35f * p
                            Image(
                                bitmap = oldBmp,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .width(mainWidth)
                                    .height(fullHeight)
                                    .offset { IntOffset(with(density) { exitShiftDp.toPx() }.roundToInt(), 0) }
                                    .alpha(1f - p)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }

                        // Current slide smoothly promotes from the small right slot into the big left slot on NEXT.
                        val startX = if (slideDirection >= 0 && p < 1f) mainWidth + gap else 0.dp
                        val startY = if (slideDirection >= 0 && p < 1f) nextTop else 0.dp
                        val startW = if (slideDirection >= 0 && p < 1f) nextWidth else mainWidth
                        val startH = if (slideDirection >= 0 && p < 1f) nextHeight else fullHeight
                        val curX = lerp(startX, 0.dp, p)
                        val curY = lerp(startY, 0.dp, p)
                        val curW = lerp(startW, mainWidth, p)
                        val curH = lerp(startH, fullHeight, p)

                        Image(
                            bitmap = currentPreviewBmp!!,
                            contentDescription = "Current slide preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .offset { IntOffset(with(density) { curX.toPx() }.roundToInt(), with(density) { curY.toPx() }.roundToInt()) }
                                .width(curW)
                                .height(curH)
                                .clip(RoundedCornerShape(10.dp))
                        )

                        // Next slide thumbnail fades/slides gently into the small right slot.
                        Column(
                            modifier = Modifier
                                .offset { IntOffset(with(density) { (mainWidth + gap + 12.dp * (1f - p)).toPx() }.roundToInt(), with(density) { nextTop.toPx() }.roundToInt()) }
                                .width(nextWidth)
                                .height(nextHeight)
                                .alpha(0.35f + 0.65f * p),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Next", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(2.dp))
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
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = currentPreviewBmp,
                            transitionSpec = {
                                val enterSlide = slideInHorizontally(tween(240)) { w -> if (slideDirection >= 0) w / 4 else -w / 4 }
                                val exitSlide = slideOutHorizontally(tween(220)) { w -> if (slideDirection >= 0) -w / 4 else w / 4 }
                                (enterSlide + fadeIn(tween(220))) togetherWith (exitSlide + fadeOut(tween(180)))
                            },
                            label = "slidePreviewAnim"
                        ) { bmp ->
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
                                    text = pres.previewStatus ?: "No slide preview yet — tap Refresh",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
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

        // 3. OPTIONAL POINTER (Touchpad + Gyroscope/Accelerometer Air Mouse + Laser toggle)
        if (showPointer) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.95f)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = pointerMode == 0,
                            onClick = {
                                pointerMode = 0
                                airMouseHeld = false
                                airMouseLocked = false
                            },
                            leadingIcon = { Icon(Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Touchpad", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = pointerMode == 1,
                            onClick = { pointerMode = 1 },
                            leadingIcon = { Icon(Icons.Default.ScreenRotation, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Air Mouse", fontSize = 11.sp) }
                        )
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(
                            onClick = {
                                laserActive = !laserActive
                                hapticPulse(false)
                                repository.sendPresentationAction("TOGGLE_LASER", includePreview = false)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(if (laserActive) "Laser ON" else "Laser", fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))

                    if (pointerMode == 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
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
                                "Drag to move pointer · tap to click",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val activeBg = if (airMouseActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                            val activeFg = if (airMouseActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(activeBg)
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onPress = {
                                                airMouseHeld = true
                                                hapticPulse(false)
                                                tryAwaitRelease()
                                                airMouseHeld = false
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = when {
                                            !hasGyro && !hasAccel -> "Motion sensor unavailable"
                                            airMouseActive -> if (hasGyro) "Aiming with gyroscope…" else "Aiming with tilt…"
                                            else -> "Hold to aim · release to pause"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = activeFg
                                    )
                                    if (hasGyro || hasAccel) {
                                        Text(
                                            text = if (hasGyro) "Move wrist to guide laser" else "Tilt phone relative to hold angle",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = activeFg.copy(alpha = 0.75f)
                                        )
                                    }
                                }
                            }
                            FilterChip(
                                selected = airMouseLocked,
                                onClick = { airMouseLocked = !airMouseLocked },
                                label = { Text(if (airMouseLocked) "Lock ON" else "Lock", fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }
        }

        // 4. PREV / NEXT BUTTONS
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
