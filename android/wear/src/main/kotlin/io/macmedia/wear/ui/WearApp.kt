package io.macmedia.wear.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.HorizontalPageIndicator
import androidx.wear.compose.material.Icon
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WearApp(bridge: WearBridgeClient) {
    val context = LocalContext.current
    val state by WearStateStore.state.collectAsState()
    val hid = remember(context) { WearHidController(context.applicationContext) }
    val hidState by hid.state.collectAsState()
    val hidMessage by hid.message.collectAsState()
    var showNoServer by remember { mutableStateOf(false) }

    val pagerState = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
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

    fun launchNoServer() {
        showNoServer = true
        val perms = WearHidController.requiredPermissions()
        if (!WearHidController.hasBluetoothPermissions(context) && perms.isNotEmpty()) {
            btPermLauncher.launch(perms)
        } else {
            hid.start()
        }
    }

    MaterialTheme {
        // Use Wear Scaffold so TimeText overlays the top curve instead of pushing
        // HorizontalPager off-screen inside a Column (which caused a black screen).
        Scaffold(
            timeText = { TimeText() },
            pageIndicator = {
                if (!showNoServer) {
                    HorizontalPageIndicator(pageIndicatorState = indicatorState)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (showNoServer) {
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
                            CompactChip(
                                onClick = {
                                    hid.stop()
                                    showNoServer = false
                                },
                                label = { Text("Back") }
                            )
                        }
                        WearHidState.READY -> {
                            Text(
                                "Pair this watch in your laptop's Bluetooth settings.",
                                style = MaterialTheme.typography.caption1,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            CompactChip(
                                onClick = {
                                    hid.stop()
                                    showNoServer = false
                                },
                                label = { Text("Back") }
                            )
                        }
                        WearHidState.STARTING -> {
                            Text(
                                "Starting Bluetooth remote…",
                                style = MaterialTheme.typography.caption1,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            CompactChip(
                                onClick = {
                                    hid.stop()
                                    showNoServer = false
                                },
                                label = { Text("Cancel") }
                            )
                        }
                        else -> {
                            Text(
                                text = hidMessage ?: WearHidController.UNSUPPORTED_MESSAGE,
                                style = MaterialTheme.typography.caption1,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            CompactChip(
                                onClick = {
                                    hid.stop()
                                    showNoServer = false
                                },
                                label = { Text("OK") }
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                    if (page == 0) {
                        // Page 1: Media controls (YouTube Chrome / Spotify / Music)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 14.dp, end = 14.dp, top = 26.dp, bottom = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Text(
                                text = if (state.connected) state.title else "Open Phone App",
                                style = MaterialTheme.typography.title3,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = state.appName.ifBlank { state.serverName },
                                style = MaterialTheme.typography.caption2,
                                color = Color.LightGray,
                                maxLines = 1
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch { bridge.sendCommand(WearPaths.COMMAND_MEDIA, "PREVIOUS_TRACK") }
                                    },
                                    colors = ButtonDefaults.secondaryButtonColors(),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = "Prev")
                                }
                                Button(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        scope.launch { bridge.sendCommand(WearPaths.COMMAND_MEDIA, "PLAY_PAUSE") }
                                    },
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Icon(
                                        if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play/Pause"
                                    )
                                }
                                Button(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch { bridge.sendCommand(WearPaths.COMMAND_MEDIA, "NEXT_TRACK") }
                                    },
                                    colors = ButtonDefaults.secondaryButtonColors(),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Default.SkipNext, contentDescription = "Next")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(
                                    onClick = { scope.launch { bridge.sendCommand(WearPaths.COMMAND_MEDIA, "VOLUME_DOWN") } },
                                    colors = ButtonDefaults.secondaryButtonColors(),
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.VolumeDown, contentDescription = "Vol down", modifier = Modifier.size(18.dp))
                                }
                                Button(
                                    onClick = { scope.launch { bridge.sendCommand(WearPaths.COMMAND_MEDIA, "VOLUME_UP") } },
                                    colors = ButtonDefaults.secondaryButtonColors(),
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.VolumeUp, contentDescription = "Vol up", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    } else {
                        // Page 2: Presentation controls + live timer
                        var running by remember { mutableStateOf(false) }
                        var elapsed by remember { mutableIntStateOf(0) }
                        LaunchedEffect(running) {
                            while (running) {
                                delay(1000L)
                                elapsed++
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                        ) {
                            Text(
                                text = "%02d:%02d".format(elapsed / 60, elapsed % 60),
                                style = MaterialTheme.typography.title2,
                                color = Color.White
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch { bridge.sendCommand(WearPaths.COMMAND_PRESENTATION, "PREV_SLIDE") }
                                    },
                                    colors = ButtonDefaults.secondaryButtonColors(),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Text("←")
                                }
                                Button(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        scope.launch { bridge.sendCommand(WearPaths.COMMAND_PRESENTATION, "NEXT_SLIDE") }
                                    },
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Text("→")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CompactChip(
                                    onClick = { running = !running },
                                    label = { Text(if (running) "Pause" else "Timer", maxLines = 1) }
                                )
                                CompactChip(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        scope.launch { bridge.sendCommand(WearPaths.COMMAND_PRESENTATION, "BLACK_SCREEN") }
                                    },
                                    label = { Text("Black", maxLines = 1) }
                                )
                            }
                            CompactChip(
                                onClick = { launchNoServer() },
                                label = { Text("No-Server", maxLines = 1) }
                            )
                        }
                    }
                }
            }
        }
    }
}
}
