package io.macmedia.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.macmedia.app.data.RemoteRepository

@Composable
fun ComputerRemoteScreen(
    repository: RemoteRepository,
    noServerMode: Boolean,
    onNoServerModeChanged: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !noServerMode,
                onClick = { onNoServerModeChanged(false) },
                label = { Text("Wi-Fi Mac") }
            )
            FilterChip(
                selected = noServerMode,
                onClick = { onNoServerModeChanged(true) },
                label = { Text("No-Server (Bluetooth)") }
            )
        }

        if (noServerMode) {
            NoServerHidPanel(repository = repository)
        } else {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Quick Actions", style = MaterialTheme.typography.titleMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { repository.sendSystemAction("VOLUME_DOWN") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Vol -") }
                        OutlinedButton(
                            onClick = { repository.sendSystemAction("TOGGLE_MUTE") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Mute") }
                        OutlinedButton(
                            onClick = { repository.sendSystemAction("VOLUME_UP") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Vol +") }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { repository.sendSystemAction("PRESS_KEY", key = "space") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Space") }
                        OutlinedButton(
                            onClick = { repository.sendSystemAction("PRESS_KEY", key = "escape") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Esc") }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { repository.sendSystemAction("SLEEP_DISPLAY") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Sleep Display") }
                        Button(
                            onClick = { repository.sendSystemAction("LOCK_SCREEN") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Lock Screen") }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Planned (Phase 9)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Full keyboard/text entry, brightness slider, and customizable macro deck will live here. Pointer and Air Mouse are inside the Present tab; use No-Server (Bluetooth) above for laptops without MacMedia installed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
