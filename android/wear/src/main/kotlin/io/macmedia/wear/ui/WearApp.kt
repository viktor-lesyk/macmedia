package io.macmedia.wear.ui

import android.content.Context
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.HorizontalPageIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.InlineSlider
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PageIndicatorState
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import io.macmedia.protocol.WearPaths
import io.macmedia.wear.WearBridgeClient
import io.macmedia.wear.WearHidController
import io.macmedia.wear.WearHidState
import io.macmedia.wear.WearStateStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PREFS_NAME = "macmedia_wear_prefs"
private const val KEY_SEEK_STEP_SEC = "seek_step_sec"
private val SEEK_STEP_OPTIONS = listOf(5, 10, 15, 30)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WearApp(bridge: WearBridgeClient) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val state by WearStateStore.state.collectAsState()
    val hid = remember(context) { WearHidController(context.applicationContext) }
    val hidState by hid.state.collectAsState()
    val hidMessage by hid.message.collectAsState()

    var showNoServer by remember { mutableStateOf(false) }
    var showScrubber by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }
    var seekStepSec by remember {
        mutableIntStateOf(
            prefs.getInt(KEY_SEEK_STEP_SEC, 10).takeIf { it in SEEK_STEP_OPTIONS } ?: 10
        )
    }

    // Volume HUD + optimistic local value for crisp feedback on buttons & rotating crown.
    var localVolume by remember { mutableIntStateOf(state.systemVolume) }
    var lastLocalVolMs by remember { mutableLongStateOf(0L) }
    var lastRotarySendMs by remember { mutableLongStateOf(0L) }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }
    var volumeHudVisibleUntilMs by remember { mutableLongStateOf(0L) }
    var volumeHudVisible by remember { mutableStateOf(false) }

    // Armed Slides Mode prevents accidentally turning pages in open Chrome PDFs.
    var slidesArmed by remember { mutableStateOf(false) }
    var slideTimerRunning by remember { mutableStateOf(false) }
    var slideElapsedSec by remember { mutableIntStateOf(0) }
    var screenBlacked by remember { mutableStateOf(false) }

    // Live 1s ticking playback position while playing so we don't spam Bluetooth.
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val mediaFocusRequester = remember { FocusRequester() }
    val scrubFocusRequester = remember { FocusRequester() }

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

    LaunchedEffect(state.isPlaying, state.positionMs, state.stateUpdatedAtMs) {
        nowMs = System.currentTimeMillis()
        while (state.isPlaying && state.durationMs > 0L) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    LaunchedEffect(slideTimerRunning) {
        while (slideTimerRunning) {
            delay(1000L)
            slideElapsedSec++
        }
    }

    LaunchedEffect(pagerState.currentPage, showScrubber, showNoServer) {
        if (showScrubber) {
            runCatching { scrubFocusRequester.requestFocus() }
        } else if (!showNoServer && pagerState.currentPage == 0) {
            runCatching { mediaFocusRequester.requestFocus() }
        }
    }

    val livePositionMs = remember(state.positionMs, state.durationMs, state.isPlaying, state.stateUpdatedAtMs, nowMs) {
        if (state.durationMs > 0L) {
            val base = state.positionMs.coerceIn(0L, state.durationMs)
            if (state.isPlaying && state.stateUpdatedAtMs > 0L) {
                (base + (nowMs - state.stateUpdatedAtMs).coerceAtLeast(0L)).coerceIn(0L, state.durationMs)
            } else {
                base
            }
        } else {
            0L
        }
    }

    val targetProgress = if (state.durationMs > 0L) {
        (livePositionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 300),
        label = "mediaProgress"
    )
    val animatedVolumeFrac by animateFloatAsState(
        targetValue = (localVolume / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 160),
        label = "volumeArc"
    )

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

    MaterialTheme {
        Scaffold(
            timeText = { TimeText() },
            pageIndicator = {
                if (!showNoServer && !showScrubber) {
                    HorizontalPageIndicator(pageIndicatorState = indicatorState)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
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
                    val maxSec = (state.durationMs / 1000L).coerceAtLeast(1L).toFloat()
                    val scrubSec = (scrubMs / 1000L).toFloat().coerceIn(0f, maxSec)
                    var scrubRotaryAccum by remember { mutableFloatStateOf(0f) }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .focusRequester(scrubFocusRequester)
                            .focusable()
                            .onRotaryScrollEvent { event ->
                                scrubRotaryAccum += event.verticalScrollPixels
                                if (scrubRotaryAccum >= 18f) {
                                    scrubRotaryAccum = 0f
                                    scrubMs = (scrubMs + seekStepSec * 1000L).coerceIn(0L, state.durationMs)
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else if (scrubRotaryAccum <= -18f) {
                                    scrubRotaryAccum = 0f
                                    scrubMs = (scrubMs - seekStepSec * 1000L).coerceIn(0L, state.durationMs)
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                true
                            }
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
                                    .basicMarquee(iterations = Int.MAX_VALUE)
                            )
                            Text(
                                text = "${formatWearTime(scrubMs)} / ${formatWearTime(state.durationMs)}",
                                style = MaterialTheme.typography.title3,
                                color = Color(0xFF38BDF8),
                                fontWeight = FontWeight.SemiBold
                            )
                            InlineSlider(
                                value = scrubSec,
                                onValueChange = { nextSec ->
                                    scrubMs = (nextSec * 1000f).toLong().coerceIn(0L, state.durationMs)
                                },
                                steps = 19,
                                decreaseIcon = { Icon(Icons.Default.FastRewind, contentDescription = "Rewind") },
                                increaseIcon = { Icon(Icons.Default.FastForward, contentDescription = "Fast forward") },
                                valueRange = 0f..maxSec,
                                segmented = false,
                                modifier = Modifier.fillMaxWidth()
                            )
                            CompactChip(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val target = scrubMs
                                    showScrubber = false
                                    scope.launch { bridge.sendMediaCommand("SEEK_TO", target) }
                                },
                                label = { Text("Done", maxLines = 1) }
                            )
                        }
                    }
                }

                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    ) {
                        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                            when (page) {
                                0 -> {
                                    // PAGE 0: Redesigned Media Remote (full marquee title, timeline, Prev/Play/Next, seek + volume, crown)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .focusRequester(mediaFocusRequester)
                                            .focusable()
                                            .onRotaryScrollEvent { event ->
                                                rotaryAccum += event.verticalScrollPixels
                                                if (rotaryAccum >= 18f) {
                                                    rotaryAccum = 0f
                                                    adjustVolume(4, throttleMs = 60L)
                                                } else if (rotaryAccum <= -18f) {
                                                    rotaryAccum = 0f
                                                    adjustVolume(-4, throttleMs = 60L)
                                                }
                                                true
                                            }
                                    ) {
                                        if (state.durationMs > 0L) {
                                            CircularProgressIndicator(
                                                progress = animatedProgress,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(2.dp),
                                                startAngle = 290f,
                                                endAngle = 250f,
                                                strokeWidth = 3.dp,
                                                indicatorColor = Color(0xFF38BDF8),
                                                trackColor = Color.White.copy(alpha = 0.10f)
                                            )
                                        }

                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 18.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.SpaceEvenly
                                        ) {
                                            // Full scrolling title — no weird bundle-ID subtitle line.
                                            Text(
                                                text = if (state.connected) state.title else "Open Phone App",
                                                style = MaterialTheme.typography.title3,
                                                color = Color.White,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 6.dp)
                                                    .basicMarquee(iterations = Int.MAX_VALUE)
                                            )

                                            // Tappable compact timeline bar (opens full-screen Scrub overlay).
                                            if (state.durationMs > 0L) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable {
                                                            scrubMs = livePositionMs
                                                            showScrubber = true
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    Text(
                                                        text = "${formatWearTime(livePositionMs)} / ${formatWearTime(state.durationMs)}",
                                                        fontSize = 10.sp,
                                                        color = Color.LightGray,
                                                        maxLines = 1
                                                    )
                                                    Spacer(Modifier.height(2.dp))
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(4.dp)
                                                            .clip(RoundedCornerShape(2.dp))
                                                            .background(Color.White.copy(alpha = 0.2f))
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                                                                .fillMaxHeight()
                                                                .background(Color(0xFF38BDF8))
                                                        )
                                                    }
                                                }
                                            } else {
                                                Spacer(Modifier.height(6.dp))
                                            }

                                            // Main row: Prev / Play-Pause / Next
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Button(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        scope.launch { bridge.sendMediaCommand("PREVIOUS_TRACK") }
                                                    },
                                                    colors = ButtonDefaults.secondaryButtonColors(),
                                                    modifier = Modifier.size(40.dp)
                                                ) {
                                                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous track")
                                                }
                                                Button(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        scope.launch { bridge.sendMediaCommand("PLAY_PAUSE") }
                                                    },
                                                    modifier = Modifier.size(52.dp)
                                                ) {
                                                    Icon(
                                                        if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                        contentDescription = "Play or pause"
                                                    )
                                                }
                                                Button(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        scope.launch { bridge.sendMediaCommand("NEXT_TRACK") }
                                                    },
                                                    colors = ButtonDefaults.secondaryButtonColors(),
                                                    modifier = Modifier.size(40.dp)
                                                ) {
                                                    Icon(Icons.Default.SkipNext, contentDescription = "Next track")
                                                }
                                            }

                                            // Lower row: -Xs / Vol- / Vol+ / +Xs
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Button(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        scope.launch {
                                                            bridge.sendMediaCommand("SEEK_BACKWARD", seekStepSec * 1000L)
                                                        }
                                                    },
                                                    colors = ButtonDefaults.secondaryButtonColors(),
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Text(
                                                        text = "-${seekStepSec}s",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                                Button(
                                                    onClick = { adjustVolume(-6) },
                                                    colors = ButtonDefaults.secondaryButtonColors(),
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(Icons.Default.VolumeDown, contentDescription = "Volume down", modifier = Modifier.size(18.dp))
                                                }
                                                Button(
                                                    onClick = { adjustVolume(6) },
                                                    colors = ButtonDefaults.secondaryButtonColors(),
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(Icons.Default.VolumeUp, contentDescription = "Volume up", modifier = Modifier.size(18.dp))
                                                }
                                                Button(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        scope.launch {
                                                            bridge.sendMediaCommand("SEEK_FORWARD", seekStepSec * 1000L)
                                                        }
                                                    },
                                                    colors = ButtonDefaults.secondaryButtonColors(),
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Text(
                                                        text = "+${seekStepSec}s",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }

                                        // Animated right-edge volume arc + floating % pill (auto-fades after 1.8s).
                                        AnimatedVisibility(
                                            visible = volumeHudVisible,
                                            enter = fadeIn(tween(120)),
                                            exit = fadeOut(tween(260))
                                        ) {
                                            Box(modifier = Modifier.fillMaxSize()) {
                                                CircularProgressIndicator(
                                                    progress = animatedVolumeFrac,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(6.dp),
                                                    startAngle = 315f,
                                                    endAngle = 45f,
                                                    strokeWidth = 4.dp,
                                                    indicatorColor = if (state.muted) Color(0xFFF59E0B) else Color(0xFF34D399),
                                                    trackColor = Color.White.copy(alpha = 0.16f)
                                                )
                                                Row(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .padding(bottom = 22.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(0xEE18181B))
                                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (state.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                                        contentDescription = null,
                                                        tint = if (state.muted) Color(0xFFF59E0B) else Color(0xFF34D399),
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Text(
                                                        text = if (state.muted) "Muted" else "$localVolume%",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                1 -> {
                                    // PAGE 1: Armed Slides Mode (unlock-only — never forces fullscreen or touches PDFs unexpectedly).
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
                                            Icon(
                                                imageVector = Icons.Default.Slideshow,
                                                contentDescription = null,
                                                tint = Color(0xFF38BDF8),
                                                modifier = Modifier.size(26.dp)
                                            )
                                            Text(
                                                text = targetName,
                                                style = MaterialTheme.typography.title3,
                                                color = Color.White,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Slide controls locked",
                                                style = MaterialTheme.typography.caption2,
                                                color = Color.LightGray,
                                                textAlign = TextAlign.Center
                                            )
                                            Chip(
                                                onClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    slidesArmed = true
                                                    scope.launch { bridge.requestRefresh() }
                                                },
                                                icon = {
                                                    Icon(
                                                        Icons.Default.Slideshow,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                },
                                                label = { Text("Enable Slides", maxLines = 1) }
                                            )
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(start = 14.dp, end = 14.dp, top = 26.dp, bottom = 18.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.SpaceEvenly
                                        ) {
                                            // Top: slide number + tappable timer (tap resets when paused).
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (state.currentSlide != null) {
                                                    val label = if (state.totalSlides != null) {
                                                        "${state.currentSlide}/${state.totalSlides}"
                                                    } else {
                                                        "#${state.currentSlide}"
                                                    }
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.title3,
                                                        color = Color(0xFF38BDF8),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                Text(
                                                    text = "%02d:%02d".format(slideElapsedSec / 60, slideElapsedSec % 60),
                                                    style = MaterialTheme.typography.title3,
                                                    color = if (slideTimerRunning) Color.White else Color.LightGray,
                                                    modifier = Modifier.clickable {
                                                        if (!slideTimerRunning && slideElapsedSec > 0) {
                                                            slideElapsedSec = 0
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                    }
                                                )
                                            }

                                            // Dominant center: huge Next + thumb-friendly Prev.
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Button(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        scope.launch { bridge.sendCommand(WearPaths.COMMAND_PRESENTATION, "PREV_SLIDE") }
                                                    },
                                                    colors = ButtonDefaults.secondaryButtonColors(),
                                                    modifier = Modifier.size(54.dp)
                                                ) {
                                                    Icon(Icons.Default.ArrowBack, contentDescription = "Previous slide", modifier = Modifier.size(26.dp))
                                                }
                                                Button(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        scope.launch { bridge.sendCommand(WearPaths.COMMAND_PRESENTATION, "NEXT_SLIDE") }
                                                    },
                                                    modifier = Modifier.size(76.dp)
                                                ) {
                                                    Icon(Icons.Default.ArrowForward, contentDescription = "Next slide", modifier = Modifier.size(34.dp))
                                                }
                                            }

                                            // Bottom: compact circular icon-only buttons (Timer, Black screen, Exit/Lock).
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Button(
                                                    onClick = {
                                                        slideTimerRunning = !slideTimerRunning
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    },
                                                    colors = if (slideTimerRunning) ButtonDefaults.primaryButtonColors() else ButtonDefaults.secondaryButtonColors(),
                                                    modifier = Modifier.size(34.dp)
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
                                                    colors = if (screenBlacked) ButtonDefaults.primaryButtonColors() else ButtonDefaults.secondaryButtonColors(),
                                                    modifier = Modifier.size(34.dp)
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
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    },
                                                    colors = ButtonDefaults.secondaryButtonColors(),
                                                    modifier = Modifier.size(34.dp)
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

                                else -> {
                                    // PAGE 2: Watch Settings (Seek interval, No-Server BT, Connection & Refresh)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
                                    ) {
                                        Text(
                                            text = "Settings",
                                            style = MaterialTheme.typography.title3,
                                            color = Color.White,
                                            modifier = Modifier.padding(bottom = 2.dp)
                                        )
                                        CompactChip(
                                            onClick = { cycleSeekStep() },
                                            label = { Text("Seek: ${seekStepSec}s", maxLines = 1) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        CompactChip(
                                            onClick = { launchNoServer() },
                                            icon = {
                                                Icon(
                                                    Icons.Default.Bluetooth,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = { Text("No-Server (BT)", maxLines = 1) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        CompactChip(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                scope.launch { bridge.requestRefresh() }
                                            },
                                            icon = {
                                                Icon(
                                                    Icons.Default.Refresh,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = "${state.serverName} · ${if (state.connected) "Online" else "Offline"}",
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
            .background(Color.Black)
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
                        colors = ButtonDefaults.secondaryButtonColors(),
                        modifier = Modifier.size(44.dp)
                    ) { Text("←") }
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            hid.sendKey(WearHidController.KEY_RIGHT)
                        },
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

private fun formatWearTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
