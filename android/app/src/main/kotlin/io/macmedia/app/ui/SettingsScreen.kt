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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.macmedia.app.data.AppUpdateState
import io.macmedia.app.data.RemoteRepository

@Composable
fun SettingsScreen(repository: RemoteRepository) {
    val saved by repository.saved.collectAsState()
    val updateState by repository.updater.state.collectAsState()
    var showTokenConfig by remember { mutableStateOf(false) }
    var repoDraft by remember(saved.updateRepo) { mutableStateOf(saved.updateRepo) }
    var tokenDraft by remember(saved.updateToken) { mutableStateOf(saved.updateToken) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Controls", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Volume keys change slides")
                        Text(
                            "Active only while on the Present tab",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = saved.volumeKeysForSlides,
                        onCheckedChange = { repository.setVolumeKeysForSlides(it) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Haptic feedback")
                        Text(
                            "Vibrate on media and slide buttons",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = saved.hapticsEnabled,
                        onCheckedChange = { repository.setHapticsEnabled(it) }
                    )
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Updates", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "v${repository.updater.currentVersion}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val statusText = when (val st = updateState) {
                    AppUpdateState.Idle -> "Check GitHub Releases for newer builds."
                    AppUpdateState.Checking -> "Checking for updates..."
                    AppUpdateState.UpToDate -> "You are on the latest version."
                    is AppUpdateState.Available -> "Update ${st.version} is available."
                    AppUpdateState.Downloading -> "Downloading APK..."
                    is AppUpdateState.ReadyToInstall -> "Installer opened for ${st.version}."
                    is AppUpdateState.Error -> st.message
                }
                Text(
                    statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (updateState is AppUpdateState.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (updateState is AppUpdateState.Available) {
                        val ver = (updateState as AppUpdateState.Available).version
                        Button(onClick = { repository.installUpdate() }) {
                            Text("Install $ver")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                repository.setUpdaterConfig(repoDraft, tokenDraft)
                                repository.checkForUpdates()
                            },
                            enabled = updateState !is AppUpdateState.Checking && updateState !is AppUpdateState.Downloading
                        ) {
                            Text("Check for Updates")
                        }
                    }
                    TextButton(onClick = { showTokenConfig = !showTokenConfig }) {
                        Text(if (showTokenConfig) "Hide" else "Repo / Token")
                    }
                }
                if (showTokenConfig) {
                    OutlinedTextField(
                        value = repoDraft,
                        onValueChange = { repoDraft = it },
                        label = { Text("GitHub repo (owner/name)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tokenDraft,
                        onValueChange = { tokenDraft = it },
                        label = { Text("GitHub PAT (only if private)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { repository.setUpdaterConfig(repoDraft, tokenDraft) },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Save")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paired Mac", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (saved.isPaired) {
                        val sec = if (saved.tlsEnabled) "Encrypted" else "Home Wi-Fi (unencrypted)"
                        "${saved.serverName} (${saved.host}:${saved.port}) · $sec"
                    } else {
                        "No paired Mac"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (saved.isPaired) {
                    OutlinedButton(
                        onClick = { repository.disconnectAndForget() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Unpair this phone")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("OnePlus Watch 3", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Mode A (Media controls) works automatically via Android Media3 while your Mac is playing.\nMode B (Presentation controls + timer) uses the optional MacMedia Wear OS app relayed through this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
