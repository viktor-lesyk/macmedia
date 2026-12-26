package io.macmedia.app.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.macmedia.app.bluetooth.BluetoothHidController
import io.macmedia.app.bluetooth.HidConnectionState
import io.macmedia.app.data.RemoteRepository

@Composable
fun NoServerHidPanel(repository: RemoteRepository) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val hid = repository.bluetoothHid
    val saved by repository.saved.collectAsState()
    val state by hid.state.collectAsState()
    val connectedName by hid.connectedName.collectAsState()
    val bondedHosts by hid.bondedHosts.collectAsState()
    val message by hid.message.collectAsState()

    val isConnected = state == HidConnectionState.CONNECTED

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            hid.start()
        }
    }

    val discoverableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        hid.refreshBondedDevices()
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        hid.start()
    }

    fun pulse(strong: Boolean = false) {
        if (saved.hapticsEnabled) {
            haptics.performHapticFeedback(if (strong) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
        }
    }

    LaunchedEffect(Unit) {
        if (BluetoothHidController.hasBluetoothPermissions(context) && state == HidConnectionState.IDLE) {
            hid.refreshBondedDevices()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Status & pairing card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("No-Server Bluetooth Remote", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Works on any laptop over Bluetooth with nothing installed — no speaker notes, slide preview, or media metadata.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = when (state) {
                        HidConnectionState.IDLE -> "Off — tap Start to enable Bluetooth remote"
                        HidConnectionState.NEEDS_PERMISSION -> "Bluetooth permission required"
                        HidConnectionState.BLUETOOTH_OFF -> "Bluetooth is turned off"
                        HidConnectionState.UNSUPPORTED -> "Not supported on this device"
                        HidConnectionState.REGISTERING -> "Starting Bluetooth remote…"
                        HidConnectionState.READY -> "Ready — pair your phone in laptop Bluetooth settings, or tap a paired device below"
                        HidConnectionState.CONNECTING -> "Connecting…"
                        HidConnectionState.CONNECTED -> "Connected to ${connectedName ?: "laptop"}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isConnected) FontWeight.SemiBold else FontWeight.Normal,
                    color = when (state) {
                        HidConnectionState.CONNECTED -> MaterialTheme.colorScheme.primary
                        HidConnectionState.UNSUPPORTED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                )
                if (!message.isNullOrBlank()) {
                    Text(
                        message!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    when (state) {
                        HidConnectionState.NEEDS_PERMISSION -> {
                            Button(
                                onClick = {
                                    val perms = BluetoothHidController.requiredPermissions()
                                    if (perms.isNotEmpty()) permissionLauncher.launch(perms) else hid.start()
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Allow Bluetooth") }
                        }
                        HidConnectionState.BLUETOOTH_OFF -> {
                            Button(
                                onClick = {
                                    runCatching { enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Turn On Bluetooth") }
                        }
                        HidConnectionState.CONNECTED -> {
                            OutlinedButton(
                                onClick = { hid.disconnectHost() },
                                modifier = Modifier.weight(1f)
                            ) { Text("Disconnect") }
                            OutlinedButton(
                                onClick = { hid.stop() },
                                modifier = Modifier.weight(1f)
                            ) { Text("Stop") }
                        }
                        HidConnectionState.READY, HidConnectionState.CONNECTING -> {
                            Button(
                                onClick = {
                                    val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                                        putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                                    }
                                    runCatching { discoverableLauncher.launch(intent) }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Discoverable") }
                            OutlinedButton(
                                onClick = { hid.stop() }
                            ) { Text("Stop") }
                        }
                        else -> {
                            Button(
                                onClick = {
                                    val perms = BluetoothHidController.requiredPermissions()
                                    if (!BluetoothHidController.hasBluetoothPermissions(context) && perms.isNotEmpty()) {
                                        permissionLauncher.launch(perms)
                                    } else {
                                        hid.start()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Start No-Server Mode") }
                        }
                    }
                }

                if (!isConnected && state == HidConnectionState.READY && bondedHosts.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Paired Devices",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    bondedHosts.take(5).forEach { host ->
                        OutlinedButton(
                            onClick = { hid.connectToHost(host.address) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Connect to ${host.name}")
                        }
                    }
                }
            }
        }

        // Slide controls card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Slides", style = MaterialTheme.typography.titleMedium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.sendKey(BluetoothHidController.KEY_LEFT)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f).height(64.dp)
                    ) { Text("← Prev") }
                    Button(
                        onClick = {
                            pulse(true)
                            hid.sendKey(BluetoothHidController.KEY_RIGHT)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1.6f).height(64.dp)
                    ) { Text("NEXT →", fontWeight = FontWeight.Bold) }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.sendKey(BluetoothHidController.KEY_F5)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Text("Start") }
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.sendKey(
                                BluetoothHidController.KEY_ENTER,
                                modifier = (BluetoothHidController.MOD_LEFT_GUI.toInt() or BluetoothHidController.MOD_LEFT_SHIFT.toInt()).toByte()
                            )
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Text("⌘⇧↵") }
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.sendKey(BluetoothHidController.KEY_B)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Text("Black") }
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.sendKey(BluetoothHidController.KEY_ESCAPE)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Text("Esc") }
                }
            }
        }

        // Media & Volume card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Media & Volume", style = MaterialTheme.typography.titleMedium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.sendConsumer(BluetoothHidController.MEDIA_PREV)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Icon(Icons.Default.SkipPrevious, contentDescription = "Previous track") }
                    Button(
                        onClick = {
                            pulse(true)
                            hid.sendConsumer(BluetoothHidController.MEDIA_PLAY_PAUSE)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1.4f)
                    ) { Icon(Icons.Default.PlayArrow, contentDescription = "Play/Pause") }
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.sendConsumer(BluetoothHidController.MEDIA_NEXT)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Icon(Icons.Default.SkipNext, contentDescription = "Next track") }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.sendConsumer(BluetoothHidController.MEDIA_VOL_DOWN)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Icon(Icons.Default.VolumeDown, contentDescription = "Volume down") }
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.sendConsumer(BluetoothHidController.MEDIA_MUTE)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Icon(Icons.Default.VolumeOff, contentDescription = "Mute") }
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.sendConsumer(BluetoothHidController.MEDIA_VOL_UP)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Icon(Icons.Default.VolumeUp, contentDescription = "Volume up") }
                }
            }
        }

        // Basic touchpad & click card
        Card(modifier = Modifier.fillMaxWidth()) {
            var pendingDx by remember { mutableFloatStateOf(0f) }
            var pendingDy by remember { mutableFloatStateOf(0f) }
            var lastSendMs by remember { mutableLongStateOf(0L) }

            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Touchpad", style = MaterialTheme.typography.titleMedium)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isConnected) 0.85f else 0.4f))
                        .pointerInput(isConnected) {
                            if (!isConnected) return@pointerInput
                            detectTapGestures {
                                pulse(false)
                                hid.clickMouse(BluetoothHidController.MOUSE_LEFT)
                            }
                        }
                        .pointerInput(isConnected) {
                            if (!isConnected) return@pointerInput
                            detectDragGestures(
                                onDragEnd = {
                                    val dx = pendingDx.toInt()
                                    val dy = pendingDy.toInt()
                                    if (dx != 0 || dy != 0) {
                                        hid.moveMouse(dx, dy)
                                        pendingDx = 0f
                                        pendingDy = 0f
                                    }
                                }
                            ) { change, dragAmount ->
                                change.consume()
                                pendingDx += dragAmount.x * 1.4f
                                pendingDy += dragAmount.y * 1.4f
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastSendMs >= 20L) {
                                    val dx = pendingDx.toInt()
                                    val dy = pendingDy.toInt()
                                    if (dx != 0 || dy != 0) {
                                        lastSendMs = now
                                        hid.moveMouse(dx, dy)
                                        pendingDx -= dx
                                        pendingDy -= dy
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (isConnected) "Drag to move · tap to click" else "Connect a laptop to use touchpad",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.clickMouse(BluetoothHidController.MOUSE_LEFT)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Text("Left Click") }
                    OutlinedButton(
                        onClick = {
                            pulse(false)
                            hid.clickMouse(BluetoothHidController.MOUSE_RIGHT)
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f)
                    ) { Text("Right Click") }
                }
            }
        }
    }
}
