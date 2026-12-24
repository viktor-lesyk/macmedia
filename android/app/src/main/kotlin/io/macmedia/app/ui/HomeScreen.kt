package io.macmedia.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.macmedia.app.data.ConnectionStatus
import io.macmedia.app.data.RemoteRepository
import io.macmedia.protocol.PairingUriParser

@Composable
fun HomeScreen(repository: RemoteRepository) {
    val status by repository.status.collectAsState()
    val saved by repository.saved.collectAsState()
    val discovered by repository.discovery.discovered.collectAsState()

    var host by remember(saved.host) { mutableStateOf(saved.host) }
    var port by remember(saved.port) { mutableStateOf(saved.port.toString()) }
    var code by remember { mutableStateOf("") }

    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents ?: return@rememberLauncherForActivityResult
        val parsed = PairingUriParser.parse(raw) ?: return@rememberLauncherForActivityResult
        host = parsed.host
        port = parsed.port.toString()
        if (!parsed.code.isNullOrBlank()) {
            code = parsed.code!!
            repository.pairWithCode(parsed.host, parsed.port, parsed.httpPort, parsed.code!!)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Connection Status", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = when (status) {
                        ConnectionStatus.AUTHENTICATED -> "Connected to ${saved.serverName} (${saved.host}:${saved.port})"
                        ConnectionStatus.CONNECTING -> "Connecting to ${host.ifBlank { "Mac" }}…"
                        ConnectionStatus.PAIR_REQUIRED -> "Pairing required — scan QR or enter 6-digit code"
                        ConnectionStatus.DISCONNECTED -> "Not connected"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val opts = ScanOptions().apply {
                            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            setPrompt("Scan the QR code in the MacMedia menu bar")
                            setBeepEnabled(false)
                        }
                        qrLauncher.launch(opts)
                    }) {
                        Text("Scan QR")
                    }
                    if (saved.isPaired && status != ConnectionStatus.AUTHENTICATED) {
                        OutlinedButton(onClick = { repository.reconnectSaved() }) {
                            Text("Reconnect")
                        }
                    }
                }
            }
        }

        if (discovered.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Discovered Macs", style = MaterialTheme.typography.titleMedium)
                    discovered.forEach { mac ->
                        OutlinedButton(
                            onClick = {
                                host = mac.host
                                port = mac.port.toString()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${mac.displayName} (${mac.host})")
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Manual Pair (Wi-Fi or Tailscale)", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Mac IP or Tailscale hostname") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit) },
                        label = { Text("WS Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { if (it.length <= 6) code = it.filter(Char::isDigit) },
                        label = { Text("6-digit code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = {
                        repository.pairWithCode(host, port.toIntOrNull() ?: 8787, 8788, code)
                    },
                    enabled = host.isNotBlank() && code.length == 6,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Pair with Mac")
                }
            }
        }
    }
}
