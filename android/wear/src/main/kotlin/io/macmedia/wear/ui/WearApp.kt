package io.macmedia.wear.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.HorizontalPageIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PageIndicatorState
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import io.macmedia.protocol.WearPaths
import io.macmedia.wear.WearBridgeClient
import io.macmedia.wear.WearHidController
import io.macmedia.wear.WearHidState
import io.macmedia.wear.WearStateStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val PREFS_NAME = "macmedia_wear_prefs"
private const val KEY_SEEK_STEP_SEC = "seek_step_sec"
private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
private val SEEK_STEP_OPTIONS = listOf(5, 10, 15, 30)

// Cohesive MacMedia dark-glass palette matching the Option A app icon.
private val WearObsidian = Color(0xFF000000)
private val WearGlassSurface = Color(0xCC111827)
private val WearGlassElevated = Color(0xD91E293B)
private val WearGlassBorder = Color(0x2EFFFFFF)
private val WearCyan = Color(0xFF38BDF8)
private val WearCyanInk = Color(0xFF04111E)
private val WearEmerald = Color(0xFF34D399)
private val WearAmber = Color(0xFFF59E0B)
private val WearCoral = Color(0xFFFB7185)
private val WearTextSecondary = Color(0xFFB8C4D4)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WearApp(
    bridge: WearBridgeClient,
    isAmbient: Boolean = false,
    rotaryEvents: Flow<Float> = emptyFlow(),
    onKeepScreenOnChanged: (Boolean) -> Unit = {},
    onEndSession: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val state by WearStateStore.state.collectAsState()
    val hid = remember(context) { WearHidController(context.applicationContext) }
    val hidState by hid.state.collectAsState()
    val hidMessage by hid.message.collectAsState()

    var showNoServer by remember { mutableStateOf(false) }
    var showScrubber by remember { mutableStateOf(false) }
    var seekStepSec by remember {
        mutableIntStateOf(
            prefs.getInt(KEY_SEEK_STEP_SEC, 10).takeIf { it in SEEK_STEP_OPTIONS } ?: 10
        )
    }
    var keepScreenOn by remember {
        mutableStateOf(prefs.getBoolean(KEY_KEEP_SCREEN_ON, false))
    }

    // Optimistic live seek state so the timeline stays smooth & accurate while seeking.
    var optimisticSeekBaseMs by remember { mutableLongStateOf(0L) }
    var optimisticSeekSetAtWallMs by remember { mutableLongStateOf(0L) }
    var optimisticSeekUntilElapsedMs by remember { mutableLongStateOf(0L) }
    var dragPositionMs by remember { mutableStateOf<Long?>(null) }
    var pendingCrownSeekJob by remember { mutableStateOf<Job?>(null) }

    // Volume HUD + optimistic local value for crisp feedback on buttons & rotating crown.
    var localVolume by remember { mutableIntStateOf(state.systemVolume) }
    var lastLocalVolMs by remember { mutableLongStateOf(0L) }
    var lastRotarySendMs by remember { mutableLongStateOf(0L) }
    var volumeHudVisibleUntilMs by remember { mutableLongStateOf(0L) }
    var volumeHudVisible by remember { mutableStateOf(false) }

    // Armed Slides Mode prevents accidentally turning pages in open Chrome PDFs.
    var slidesArmed by remember { mutableStateOf(false) }
    var slideTimerRunning by remember { mutableStateOf(false) }
    var slideElapsedSec by remember { mutableIntStateOf(0) }
    var screenBlacked by remember { mutableStateOf(false) }
    var localSlideStep by remember { mutableIntStateOf(1) }

    // Live 1s ticking playback position while playing so we don't spam Bluetooth.
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val pagerState = rememberPagerState(pageCount = { 3 })
    val settingsListState = rememberScalingLazyListState()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    val artworkBmp = remember(state.artworkBase64) { decodeWearArtwork(state.artworkBase64) }

    val indicatorState = remember(pagerState) {
        object : PageIndicatorState {
            override val pageCount: Int get() = pagerState.pageCount
            override val selectedPage: Int get() = pagerState.currentPage
            override val pageOffset: Float get() = pagerState.currentPageOffsetFraction
        }
    }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            hid.start()
        }
    }

    DisposableEffect(hid) {
        onDispose { hid.release() }
    }

    LaunchedEffect(keepScreenOn) {
        onKeepScreenOnChanged(keepScreenOn)
    }

    LaunchedEffect(Unit) {
        bridge.requestRefresh()
    }

    LaunchedEffect(state.systemVolume) {
        if (SystemClock.elapsedRealtime() - lastLocalVolMs > 500L) {
            localVolume = state.systemVolume.coerceIn(0, 100)
        }
    }

    LaunchedEffect(volumeHudVisibleUntilMs) {
        if (volumeHudVisibleUntilMs > 0L) {
            volumeHudVisible = true
            val remaining = (volumeHudVisibleUntilMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            delay(remaining)
            volumeHudVisible = false
        }
    }

    LaunchedEffect(state.isPlaying, state.positionMs, state.stateUpdatedAtMs, optimisticSeekUntilElapsedMs) {
        nowMs = System.currentTimeMillis()
        while (state.isPlaying && state.durationMs > 0L) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    LaunchedEffect(state.activePresentationTitle, state.activePresentationApp) {
        localSlideStep = 1
    }

    LaunchedEffect(slideTimerRunning) {
        while (slideTimerRunning) {
            delay(1000L)
            slideElapsedSec++
        }
    }

    val livePositionMs = remember(
        state.positionMs,
        state.durationMs,
        state.isPlaying,
        state.stateUpdatedAtMs,
        optimisticSeekBaseMs,
        optimisticSeekSetAtWallMs,
        optimisticSeekUntilElapsedMs,
        nowMs
    ) {
        if (state.durationMs <= 0L) return@remember 0L
        val useOptimistic = SystemClock.elapsedRealtime() < optimisticSeekUntilElapsedMs
        val base = if (useOptimistic) optimisticSeekBaseMs else state.positionMs
        val refWall = if (useOptimistic) optimisticSeekSetAtWallMs else state.stateUpdatedAtMs
        val clampedBase = base.coerceIn(0L, state.durationMs)
        if (state.isPlaying && refWall > 0L) {
            (clampedBase + (nowMs - refWall).coerceAtLeast(0L)).coerceIn(0L, state.durationMs)
        } else {
            clampedBase
        }
    }

    val targetProgress = if (state.durationMs > 0L) {
        (livePositionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 250),
        label = "mediaProgress"
    )
    val animatedVolumeFrac by animateFloatAsState(
        targetValue = (localVolume / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 160),
        label = "volumeArc"
    )
    val playCorner by animateDpAsState(
        targetValue = if (state.isPlaying) 16.dp else 28.dp,
        animationSpec = tween(durationMillis = 220),
        label = "playCorner"
    )

    fun setOptimisticPosition(targetMs: Long) {
        val clamped = if (state.durationMs > 0L) targetMs.coerceIn(0L, state.durationMs) else targetMs.coerceAtLeast(0L)
        val wall = System.currentTimeMillis()
        optimisticSeekBaseMs = clamped
        optimisticSeekSetAtWallMs = wall
        optimisticSeekUntilElapsedMs = SystemClock.elapsedRealtime() + 1800L
        nowMs = wall
    }

    fun seekBySeconds(deltaSec: Int) {
        val deltaMs = deltaSec * 1000L
        val nextPos = (livePositionMs + deltaMs).coerceIn(0L, state.durationMs.coerceAtLeast(0L))
        setOptimisticPosition(nextPos)
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            if (deltaMs >= 0L) {
                bridge.sendMediaCommand("SEEK_FORWARD", deltaMs)
            } else {
                bridge.sendMediaCommand("SEEK_BACKWARD", -deltaMs)
            }
        }
    }

    fun seekToPosition(targetMs: Long) {
        val clamped = targetMs.coerceIn(0L, state.durationMs.coerceAtLeast(0L))
        setOptimisticPosition(clamped)
        scope.launch { bridge.sendMediaCommand("SEEK_TO", clamped) }
    }

    fun adjustVolume(delta: Int, throttleMs: Long = 0L) {
        val now = SystemClock.elapsedRealtime()
        val next = (localVolume + delta).coerceIn(0, 100)
        localVolume = next
        lastLocalVolMs = now
        volumeHudVisibleUntilMs = now + 1800L
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (throttleMs == 0L || now - lastRotarySendMs >= throttleMs) {
            lastRotarySendMs = now
            scope.launch { bridge.sendMediaCommand("SET_VOLUME", next.toLong()) }
        }
    }

    fun toggleMute() {
        val now = SystemClock.elapsedRealtime()
        lastLocalVolMs = now
        volumeHudVisibleUntilMs = now + 1800L
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch { bridge.sendMediaCommand("TOGGLE_MUTE") }
    }

    fun launchNoServer() {
        showNoServer = true
        val perms = WearHidController.requiredPermissions()
        if (!WearHidController.hasBluetoothPermissions(context) && perms.isNotEmpty()) {
            btPermLauncher.launch(perms)
        } else {
            hid.start()
        }
    }

    fun cycleSeekStep() {
        val idx = SEEK_STEP_OPTIONS.indexOf(seekStepSec)
        val next = SEEK_STEP_OPTIONS[(idx + 1) % SEEK_STEP_OPTIONS.size]
        seekStepSec = next
        prefs.edit().putInt(KEY_SEEK_STEP_SEC, next).apply()
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun toggleKeepScreenOn() {
        val next = !keepScreenOn
        keepScreenOn = next
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, next).apply()
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    // Activity-level hardware crown routing (works reliably inside HorizontalPager on OnePlus Watch 3).
    val latestIsAmbient by rememberUpdatedState(isAmbient)
    val latestShowNoServer by rememberUpdatedState(showNoServer)
    val latestShowScrubber by rememberUpdatedState(showScrubber)
    val latestPage by rememberUpdatedState(pagerState.currentPage)
    val latestSeekStepSec by rememberUpdatedState(seekStepSec)
    val latestLivePosMs by rememberUpdatedState(livePositionMs)
    val latestDurationMs by rememberUpdatedState(state.durationMs)
    val latestLocalVol by rememberUpdatedState(localVolume)

    LaunchedEffect(rotaryEvents) {
        var crownAccum = 0f
        rotaryEvents.collect { delta ->
            if (latestIsAmbient || latestShowNoServer) return@collect
            if (latestPage == 2 && !latestShowScrubber) {
                scope.launch { settingsListState.scrollBy(delta * 96f) }
                return@collect
            }
            if (latestPage == 1 && !latestShowScrubber) return@collect

            crownAccum += delta
            val dir = when {
                crownAccum >= 0.35f -> 1
                crownAccum <= -0.35f -> -1
                else -> 0
            }
            if (dir == 0) return@collect
            crownAccum = 0f

            if (latestShowScrubber) {
                val dur = latestDurationMs.coerceAtLeast(0L)
                if (dur <= 0L) return@collect
                val nextMs = (latestLivePosMs + dir * latestSeekStepSec * 1000L).coerceIn(0L, dur)
                setOptimisticPosition(nextMs)
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                pendingCrownSeekJob?.cancel()
                pendingCrownSeekJob = scope.launch {
                    delay(180L)
                    bridge.sendMediaCommand("SEEK_TO", nextMs)
                }
            } else if (latestPage == 0) {
                val now = SystemClock.elapsedRealtime()
                val nextVol = (latestLocalVol + dir * 5).coerceIn(0, 100)
                localVolume = nextVol
                lastLocalVolMs = now
                volumeHudVisibleUntilMs = now + 1800L
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (now - lastRotarySendMs >= 60L) {
                    lastRotarySendMs = now
                    scope.launch { bridge.sendMediaCommand("SET_VOLUME", nextVol.toLong()) }
                }
            }
        }
    }

    MaterialTheme {
        // Pure-black, burn-in-safe Always-On Ambient screen keeps MacMedia in the foreground when waking.
        if (isAmbient) {
            Scaffold(
                timeText = { TimeText() },
                modifier = Modifier
                    .fillMaxSize()
                    .background(WearObsidian)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(WearObsidian)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (slidesArmed) {
                        val label = when {
                            state.currentSlide != null && state.totalSlides != null -> "${state.currentSlide} / ${state.totalSlides}"
                            state.currentSlide != null -> "#${state.currentSlide}"
                            else -> "#$localSlideStep"
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.title1.copy(fontFeatureSettings = "tnum"),
                            color = Color(0xFFB0B0B0),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "%02d:%02d".format(slideElapsedSec / 60, slideElapsedSec % 60),
                            style = MaterialTheme.typography.title2.copy(fontFeatureSettings = "tnum"),
                            color = Color(0xFF888888),
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.body1,
                            color = Color(0xFFA0A0A0),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.durationMs > 0L) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "${formatWearTime(livePositionMs)} / ${formatWearTime(state.durationMs)}",
                                style = MaterialTheme.typography.caption1.copy(fontFeatureSettings = "tnum"),
                                color = Color(0xFF707070)
                            )
                        }
                    }
                }
            }
            return@MaterialTheme
        }

        Scaffold(
            timeText = { TimeText() },
            positionIndicator = {
                if (!showNoServer && !showScrubber && pagerState.currentPage == 2) {
                    PositionIndicator(scalingLazyListState = settingsListState)
                }
            },
            pageIndicator = {
                if (!showNoServer && !showScrubber) {
                    HorizontalPageIndicator(pageIndicatorState = indicatorState)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .background(WearObsidian)
        ) {
            when {
                showNoServer -> {
                    NoServerOverlay(
                        hid = hid,
                        hidState = hidState,
                        hidMessage = hidMessage,
                        onBack = {
                            hid.stop()
                            showNoServer = false
                        }
                    )
                }

                showScrubber -> {
                    val displayedScrubMs = dragPositionMs ?: livePositionMs
                    val scrubFraction = if (state.durationMs > 0L) {
                        (displayedScrubMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val smallStep = seekStepSec
                    val bigStep = if (seekStepSec >= 30) 60 else 30

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    listOf(Color(0x331D4ED8), WearObsidian)
                                )
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Text(
                                text = state.title,
                                style = MaterialTheme.typography.caption1,
                                color = Color.White,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                                    .basicMarquee(iterations = Int.MAX_VALUE)
                            )
                            Text(
                                text = "${formatWearTime(displayedScrubMs)} / ${formatWearTime(state.durationMs)}",
                                style = MaterialTheme.typography.title3.copy(fontFeatureSettings = "tnum"),
                                color = WearCyan,
                                fontWeight = FontWeight.SemiBold
                            )

                            // Live interactive straight seek bar with tap + drag thumb handle.
                            val density = LocalDensity.current
                            val thumbSize = 14.dp
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .padding(horizontal = 4.dp)
                                    .pointerInput(state.durationMs) {
                                        if (state.durationMs <= 0L) return@pointerInput
                                        detectTapGestures { offset ->
                                            val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                            val target = (frac * state.durationMs).toLong()
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            seekToPosition(target)
                                        }
                                    }
                                    .pointerInput(state.durationMs) {
                                        if (state.durationMs <= 0L) return@pointerInput
                                        detectHorizontalDragGestures(
                                            onDragStart = { offset ->
                                                val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                dragPositionMs = (frac * state.durationMs).toLong()
                                            },
                                            onHorizontalDrag = { change, _ ->
                                                change.consume()
                                                val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                dragPositionMs = (frac * state.durationMs).toLong()
                                            },
                                            onDragCancel = {
                                                dragPositionMs = null
                                            },
                                            onDragEnd = {
                                                val target = dragPositionMs
                                                dragPositionMs = null
                                                if (target != null) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    seekToPosition(target)
                                                }
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                val trackWidthPx = with(density) { (maxWidth - thumbSize).coerceAtLeast(0.dp).toPx() }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.White.copy(alpha = 0.22f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(scrubFraction)
                                            .fillMaxHeight()
                                            .background(WearCyan)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset((trackWidthPx * scrubFraction).roundToInt(), 0) }
                                        .size(thumbSize)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                        .border(2.dp, WearCyan, CircleShape)
                                )
                            }

                            // 4 clear live fixed-step buttons (-30s, -10s, +10s, +30s).
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(-bigStep, -smallStep, smallStep, bigStep).forEach { delta ->
                                    val label = if (delta > 0) "+${delta}s" else "${delta}s"
                                    val isSmall = delta == smallStep || delta == -smallStep
                                    Button(
                                        onClick = { seekBySeconds(delta) },
                                        colors = ButtonDefaults.buttonColors(
                                            backgroundColor = if (isSmall) WearGlassElevated else WearGlassSurface,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .size(width = 40.dp, height = 32.dp)
                                            .border(1.dp, WearGlassBorder, CircleShape)
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            CompactChip(
                                onClick = {
                                    pendingCrownSeekJob?.cancel()
                                    dragPositionMs = null
                                    showScrubber = false
                                },
                                colors = ChipDefaults.primaryChipColors(
                                    backgroundColor = WearCyan,
                                    contentColor = WearCyanInk
                                ),
                                label = { Text("Back", fontWeight = FontWeight.SemiBold, maxLines = 1) }
                            )
                        }
                    }
                }

                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(WearObsidian)
                    ) {
                        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                            when (page) {
                                0 -> {
                                    // PAGE 0: Media Remote — Playback strictly separated from Audio
                                    Box(
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        // Ambient blurred artwork backdrop or subtle indigo/cyan radial glow
                                        if (artworkBmp != null) {
                                            val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                Modifier.blur(14.dp)
                                            } else {
                                                Modifier
                                            }
                                            Image(
                                                bitmap = artworkBmp,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .alpha(0.42f)
                                                    .then(blurMod)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        Brush.radialGradient(
                                                            listOf(
                                                                Color(0x880B1120),
                                                                Color(0xD9050811),
                                                                WearObsidian
                                                            )
                                                        )
                                                    )
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        Brush.radialGradient(
                                                            listOf(Color(0x331D4ED8), WearObsidian)
                                                        )
                                                    )
                                            )
                                        }

                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(start = 14.dp, end = 14.dp, top = 26.dp, bottom = 18.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.SpaceEvenly
                                        ) {
                                            // 1. Full marquee video title
                                            Text(
                                                text = if (state.connected) state.title else "Open Phone App",
                                                style = MaterialTheme.typography.title3,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp)
                                                    .basicMarquee(iterations = Int.MAX_VALUE)
                                            )

                                            // 2. Playback Timeline + Seek row (-Xs | straight bar | +Xs)
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Button(
                                                    onClick = { seekBySeconds(-seekStepSec) },
                                                    colors = ButtonDefaults.buttonColors(
                                                        backgroundColor = WearGlassSurface,
                                                        contentColor = Color.White
                                                    ),
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .border(1.dp, WearGlassBorder, CircleShape)
                                                ) {
                                                    Text(
                                                        text = "-${seekStepSec}s",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }

                                                if (state.durationMs > 0L) {
                                                    Column(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .clickable {
                                                                dragPositionMs = null
                                                                showScrubber = true
                                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                            .padding(horizontal = 2.dp, vertical = 4.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally
                                                    ) {
                                                        Text(
                                                            text = "${formatWearTime(livePositionMs)} / ${formatWearTime(state.durationMs)}",
                                                            style = MaterialTheme.typography.caption2.copy(
                                                                fontSize = 10.sp,
                                                                fontFeatureSettings = "tnum"
                                                            ),
                                                            color = WearTextSecondary,
                                                            maxLines = 1
                                                        )
                                                        Spacer(Modifier.height(3.dp))
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(5.dp)
                                                                .clip(RoundedCornerShape(2.5.dp))
                                                                .background(Color.White.copy(alpha = 0.22f))
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                                                                    .fillMaxHeight()
                                                                    .background(WearCyan)
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    Spacer(Modifier.weight(1f))
                                                }

                                                Button(
                                                    onClick = { seekBySeconds(seekStepSec) },
                                                    colors = ButtonDefaults.buttonColors(
                                                        backgroundColor = WearGlassSurface,
                                                        contentColor = Color.White
                                                    ),
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .border(1.dp, WearGlassBorder, CircleShape)
                                                ) {
                                                    Text(
                                                        text = "+${seekStepSec}s",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }

                                            // 3. Main Transport row: Prev / Morphing Play-Pause squircle / Next
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Button(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        scope.launch { bridge.sendMediaCommand("PREVIOUS_TRACK") }
                                                    },
                                                    colors = ButtonDefaults.buttonColors(
                                                        backgroundColor = WearGlassElevated,
                                                        contentColor = Color.White
                                                    ),
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .border(1.dp, WearGlassBorder, CircleShape)
                                                ) {
                                                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous track")
                                                }
                                                Button(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        scope.launch { bridge.sendMediaCommand("PLAY_PAUSE") }
                                                    },
                                                    shape = RoundedCornerShape(playCorner),
                                                    colors = ButtonDefaults.buttonColors(
                                                        backgroundColor = WearCyan,
                                                        contentColor = WearCyanInk
                                                    ),
                                                    modifier = Modifier.size(52.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                        contentDescription = "Play or pause",
                                                        modifier = Modifier.size(28.dp)
                                                    )
                                                }
                                                Button(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        scope.launch { bridge.sendMediaCommand("NEXT_TRACK") }
                                                    },
                                                    colors = ButtonDefaults.buttonColors(
                                                        backgroundColor = WearGlassElevated,
                                                        contentColor = Color.White
                                                    ),
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .border(1.dp, WearGlassBorder, CircleShape)
                                                ) {
                                                    Icon(Icons.Default.SkipNext, contentDescription = "Next track")
                                                }
                                            }

                                            // 4. Dedicated Audio-only capsule (Vol− | % / Mute | Vol+)
                                            Row(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(WearGlassSurface, CircleShape)
                                                    .border(1.dp, WearGlassBorder, CircleShape)
                                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Button(
                                                    onClick = { adjustVolume(-6) },
                                                    colors = ButtonDefaults.buttonColors(
                                                        backgroundColor = Color.Transparent,
                                                        contentColor = Color.White
                                                    ),
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(Icons.Default.VolumeDown, contentDescription = "Volume down", modifier = Modifier.size(18.dp))
                                                }
                                                Text(
                                                    text = if (state.muted) "Muted" else "$localVolume%",
                                                    style = MaterialTheme.typography.caption2.copy(
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        fontFeatureSettings = "tnum"
                                                    ),
                                                    color = if (state.muted) WearAmber else Color.White,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .clickable { toggleMute() }
                                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                                )
                                                Button(
                                                    onClick = { adjustVolume(6) },
                                                    colors = ButtonDefaults.buttonColors(
                                                        backgroundColor = Color.Transparent,
                                                        contentColor = Color.White
                                                    ),
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(Icons.Default.VolumeUp, contentDescription = "Volume up", modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }

                                        // Full 360° green volume circle + dark-glass floating % pill (auto-fades after 1.8s).
                                        AnimatedVisibility(
                                            visible = volumeHudVisible,
                                            enter = fadeIn(tween(120)),
                                            exit = fadeOut(tween(260))
                                        ) {
                                            val accent = if (state.muted) WearAmber else WearEmerald
                                            Box(modifier = Modifier.fillMaxSize()) {
                                                CircularProgressIndicator(
                                                    progress = animatedVolumeFrac,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(2.dp),
                                                    startAngle = 270f,
                                                    endAngle = 270f,
                                                    strokeWidth = 4.dp,
                                                    indicatorColor = accent,
                                                    trackColor = Color.White.copy(alpha = 0.16f)
                                                )
                                                Row(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .padding(bottom = 22.dp)
                                                        .clip(CircleShape)
                                                        .background(WearGlassSurface)
                                                        .border(1.dp, WearGlassBorder, CircleShape)
                                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (state.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                                        contentDescription = null,
                                                        tint = accent,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Text(
                                                        text = if (state.muted) "Muted" else "$localVolume%",
                                                        style = MaterialTheme.typography.caption2.copy(
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            fontFeatureSettings = "tnum"
                                                        ),
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                1 -> {
                                    // PAGE 1: Spacious Slides Cockpit (Standby lock + Active asymmetric controls)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.radialGradient(
                                                    listOf(Color(0x2E312E81), WearObsidian)
                                                )
                                            )
                                    ) {
                                        if (!slidesArmed) {
                                            val targetName = state.activePresentationTitle.ifBlank {
                                                state.activePresentationApp.ifBlank { "No deck detected" }
                                            }
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 20.dp, vertical = 26.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(WearGlassSurface)
                                                        .border(1.dp, WearGlassBorder, CircleShape)
                                                        .padding(horizontal = 10.dp, vertical = 3.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .clip(CircleShape)
                                                            .background(if (state.connected) WearEmerald else WearTextSecondary)
                                                    )
                                                    Text(
                                                        text = if (state.connected) "Connected" else "Offline",
                                                        style = MaterialTheme.typography.caption2,
                                                        color = WearTextSecondary
                                                    )
                                                }
                                                Text(
                                                    text = targetName,
                                                    style = MaterialTheme.typography.title3,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White,
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Controls locked",
                                                    style = MaterialTheme.typography.caption2,
                                                    color = WearTextSecondary,
                                                    textAlign = TextAlign.Center
                                                )
                                                Chip(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        slidesArmed = true
                                                        scope.launch { bridge.requestRefresh() }
                                                    },
                                                    colors = ChipDefaults.primaryChipColors(
                                                        backgroundColor = WearCyan,
                                                        contentColor = WearCyanInk
                                                    ),
                                                    icon = {
                                                        Icon(
                                                            Icons.Default.Slideshow,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    },
                                                    label = { Text("Enable Slides", fontWeight = FontWeight.SemiBold, maxLines = 1) }
                                                )
                                            }
                                        } else {
                                            val timerColor = when {
                                                slideElapsedSec >= 1800 -> WearCoral
                                                slideElapsedSec >= 900 -> WearAmber
                                                slideTimerRunning -> Color.White
                                                else -> WearTextSecondary
                                            }
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(start = 14.dp, end = 14.dp, top = 28.dp, bottom = 20.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.SpaceEvenly
                                            ) {
                                                // Top dark-glass pill: slide counter + tabular timer (tap resets when paused).
                                                Row(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(WearGlassSurface)
                                                        .border(1.dp, WearGlassBorder, CircleShape)
                                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    val slideLabel = when {
                                                        state.currentSlide != null && state.totalSlides != null -> "${state.currentSlide} / ${state.totalSlides}"
                                                        state.currentSlide != null -> "#${state.currentSlide}"
                                                        else -> "#$localSlideStep"
                                                    }
                                                    Text(
                                                        text = slideLabel,
                                                        style = MaterialTheme.typography.title3.copy(
                                                            fontSize = 14.sp,
                                                            fontFeatureSettings = "tnum"
                                                        ),
                                                        color = WearCyan,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = if (state.currentSlide == null) {
                                                            Modifier.clickable {
                                                                localSlideStep = 1
                                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                                    Text(
                                                        text = "%02d:%02d".format(slideElapsedSec / 60, slideElapsedSec % 60),
                                                        style = MaterialTheme.typography.title3.copy(
                                                            fontSize = 14.sp,
                                                            fontFeatureSettings = "tnum"
                                                        ),
                                                        color = timerColor,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.clickable {
                                                            if (!slideTimerRunning && slideElapsedSec > 0) {
                                                                slideElapsedSec = 0
                                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                        }
                                                    )
                                                }

                                                // Asymmetric dominant center: compact Prev circle + wide NEXT pill
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Button(
                                                        onClick = {
                                                            localSlideStep = (localSlideStep - 1).coerceAtLeast(1)
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            scope.launch { bridge.sendCommand(WearPaths.COMMAND_PRESENTATION, "PREV_SLIDE") }
                                                        },
                                                        colors = ButtonDefaults.buttonColors(
                                                            backgroundColor = WearGlassElevated,
                                                            contentColor = Color.White
                                                        ),
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .border(1.dp, WearGlassBorder, CircleShape)
                                                    ) {
                                                        Icon(Icons.Default.ArrowBack, contentDescription = "Previous slide", modifier = Modifier.size(24.dp))
                                                    }
                                                    Button(
                                                        onClick = {
                                                            localSlideStep += 1
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            scope.launch { bridge.sendCommand(WearPaths.COMMAND_PRESENTATION, "NEXT_SLIDE") }
                                                        },
                                                        shape = RoundedCornerShape(34.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            backgroundColor = WearCyan,
                                                            contentColor = WearCyanInk
                                                        ),
                                                        modifier = Modifier
                                                            .width(104.dp)
                                                            .height(68.dp)
                                                    ) {
                                                        Icon(Icons.Default.ArrowForward, contentDescription = "Next slide", modifier = Modifier.size(34.dp))
                                                    }
                                                }

                                                // Bottom: 3 compact dark-glass circular icon-only buttons
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Button(
                                                        onClick = {
                                                            slideTimerRunning = !slideTimerRunning
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        },
                                                        colors = if (slideTimerRunning) {
                                                            ButtonDefaults.buttonColors(backgroundColor = WearCyan, contentColor = WearCyanInk)
                                                        } else {
                                                            ButtonDefaults.buttonColors(backgroundColor = WearGlassElevated, contentColor = Color.White)
                                                        },
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .border(1.dp, WearGlassBorder, CircleShape)
                                                    ) {
                                                        Icon(
                                                            imageVector = if (slideTimerRunning) Icons.Default.Pause else Icons.Default.Timer,
                                                            contentDescription = if (slideTimerRunning) "Pause timer" else "Start timer",
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                    Button(
                                                        onClick = {
                                                            screenBlacked = !screenBlacked
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            scope.launch { bridge.sendCommand(WearPaths.COMMAND_PRESENTATION, "BLACK_SCREEN") }
                                                        },
                                                        colors = if (screenBlacked) {
                                                            ButtonDefaults.buttonColors(backgroundColor = WearAmber, contentColor = WearCyanInk)
                                                        } else {
                                                            ButtonDefaults.buttonColors(backgroundColor = WearGlassElevated, contentColor = Color.White)
                                                        },
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .border(1.dp, WearGlassBorder, CircleShape)
                                                    ) {
                                                        Icon(
                                                            imageVector = if (screenBlacked) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                            contentDescription = "Toggle black screen",
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                    Button(
                                                        onClick = {
                                                            slidesArmed = false
                                                            localSlideStep = 1
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        },
                                                        colors = ButtonDefaults.buttonColors(
                                                            backgroundColor = WearGlassElevated,
                                                            contentColor = Color.White
                                                        ),
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .border(1.dp, WearGlassBorder, CircleShape)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Close,
                                                            contentDescription = "Lock slide controls",
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                else -> {
                                    // PAGE 2: Native curved ScalingLazyColumn Settings (rotary-scrollable)
                                    val settingsChipColors = ChipDefaults.chipColors(
                                        backgroundColor = WearGlassElevated,
                                        contentColor = Color.White,
                                        secondaryContentColor = WearTextSecondary,
                                        iconColor = WearCyan
                                    )
                                    ScalingLazyColumn(
                                        state = settingsListState,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 28.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(WearObsidian)
                                    ) {
                                        item {
                                            ListHeader {
                                                Text(
                                                    text = "Settings",
                                                    style = MaterialTheme.typography.title3,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                        item {
                                            Chip(
                                                onClick = { cycleSeekStep() },
                                                colors = settingsChipColors,
                                                icon = {
                                                    Icon(
                                                        Icons.Default.FastForward,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                },
                                                label = { Text("Seek step", maxLines = 1) },
                                                secondaryLabel = { Text("$seekStepSec seconds", maxLines = 1) },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        item {
                                            Chip(
                                                onClick = { toggleKeepScreenOn() },
                                                colors = settingsChipColors,
                                                icon = {
                                                    Icon(
                                                        Icons.Default.LightMode,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                },
                                                label = { Text("Keep screen on", maxLines = 1) },
                                                secondaryLabel = {
                                                    Text(
                                                        text = if (keepScreenOn) "On · Stays bright" else "Off · Uses Ambient mode",
                                                        maxLines = 1
                                                    )
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        item {
                                            Chip(
                                                onClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    scope.launch { bridge.requestRefresh() }
                                                },
                                                colors = settingsChipColors,
                                                icon = {
                                                    Icon(
                                                        Icons.Default.Refresh,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        text = state.serverName,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                secondaryLabel = {
                                                    Text(
                                                        text = if (state.connected) "Connected · Tap to sync" else "Offline · Tap to retry",
                                                        maxLines = 1
                                                    )
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        item {
                                            Chip(
                                                onClick = { launchNoServer() },
                                                colors = settingsChipColors,
                                                icon = {
                                                    Icon(
                                                        Icons.Default.Bluetooth,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                },
                                                label = { Text("No-Server (BT)", maxLines = 1) },
                                                secondaryLabel = { Text("Direct Bluetooth HID", maxLines = 1) },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        item {
                                            Chip(
                                                onClick = onEndSession,
                                                colors = ChipDefaults.chipColors(
                                                    backgroundColor = WearGlassSurface,
                                                    contentColor = WearCoral,
                                                    secondaryContentColor = WearTextSecondary,
                                                    iconColor = WearCoral
                                                ),
                                                icon = {
                                                    Icon(
                                                        Icons.Default.Close,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                },
                                                label = { Text("End session", maxLines = 1) },
                                                secondaryLabel = { Text("Stop active watch remote", maxLines = 1) },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoServerOverlay(
    hid: WearHidController,
    hidState: WearHidState,
    hidMessage: String?,
    onBack: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WearObsidian)
            .padding(horizontal = 18.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        when (hidState) {
            WearHidState.CONNECTED -> {
                Text("No-Server BT", style = MaterialTheme.typography.title3, color = Color.White)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            hid.sendKey(WearHidController.KEY_LEFT)
                        },
                        colors = ButtonDefaults.buttonColors(
                            backgroundColor = WearGlassElevated,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(44.dp)
                            .border(1.dp, WearGlassBorder, CircleShape)
                    ) { Text("←") }
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            hid.sendKey(WearHidController.KEY_RIGHT)
                        },
                        colors = ButtonDefaults.buttonColors(
                            backgroundColor = WearCyan,
                            contentColor = WearCyanInk
                        ),
                        modifier = Modifier.size(54.dp)
                    ) { Text("→") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactChip(onClick = { hid.sendKey(WearHidController.KEY_B) }, label = { Text("Black") })
                    CompactChip(onClick = { hid.sendPlayPause() }, label = { Text("Play") })
                }
                CompactChip(onClick = onBack, label = { Text("Back") })
            }
            WearHidState.READY -> {
                Text(
                    "Pair this watch in your laptop's Bluetooth settings.",
                    style = MaterialTheme.typography.caption1,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                CompactChip(onClick = onBack, label = { Text("Back") })
            }
            WearHidState.STARTING -> {
                Text(
                    "Starting Bluetooth remote…",
                    style = MaterialTheme.typography.caption1,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                CompactChip(onClick = onBack, label = { Text("Cancel") })
            }
            else -> {
                Text(
                    text = hidMessage ?: WearHidController.UNSUPPORTED_MESSAGE,
                    style = MaterialTheme.typography.caption1,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                CompactChip(onClick = onBack, label = { Text("OK") })
            }
        }
    }
}

private fun decodeWearArtwork(base64: String?): ImageBitmap? {
    if (base64.isNullOrBlank()) return null
    return runCatching {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

private fun formatWearTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
