package io.macmedia.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import io.macmedia.app.data.RemoteRepository
import kotlinx.coroutines.delay

@Composable
fun PresentationScreen(repository: RemoteRepository) {
    val pres by repository.presentationState.collectAsState()
    val saved by repository.saved.collectAsState()
    val haptics = LocalHapticFeedback.current

    var timerRunning by rememberSaveable { mutableStateOf(false) }
    var elapsedSec by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(timerRunning) {
        while (timerRunning) {
            delay(1000L)
            elapsedSec += 1
        }
    }

    val bump = {
        if (saved.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(pres.activeApp ?: "Ready to present", style = MaterialTheme.typography.titleSmall)
                Text(pres.adapterId, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }

        // Giant thumb-friendly Next / Prev buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { bump(); repository.sendPresentationAction("PREV_SLIDE") },
                modifier = Modifier
                    .weight(1f)
                    .height(150.dp)
            ) {
                Text("← Prev", style = MaterialTheme.typography.titleLarge)
            }
            Button(
                onClick = { bump(); repository.sendPresentationAction("NEXT_SLIDE") },
                modifier = Modifier
                    .weight(1.5f)
                    .height(150.dp)
            ) {
                Text("Next →", style = MaterialTheme.typography.headlineSmall)
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { bump(); repository.sendPresentationAction("START") },
                modifier = Modifier.weight(1f)
            ) { Text("Start") }
            OutlinedButton(
                onClick = { bump(); repository.sendPresentationAction("END") },
                modifier = Modifier.weight(1f)
            ) { Text("End") }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { bump(); repository.sendPresentationAction("BLACK_SCREEN") },
                modifier = Modifier.weight(1f)
            ) { Text("Black Screen") }
            OutlinedButton(
                onClick = { bump(); repository.sendPresentationAction("WHITE_SCREEN") },
                modifier = Modifier.weight(1f)
            ) { Text("White Screen") }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60),
                    style = MaterialTheme.typography.displaySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { timerRunning = !timerRunning }) {
                        Text(if (timerRunning) "Pause Timer" else "Start Timer")
                    }
                    OutlinedButton(onClick = { timerRunning = false; elapsedSec = 0 }) {
                        Text("Reset")
                    }
                }
                if (saved.volumeKeysForSlides) {
                    Text(
                        "Tip: Hardware volume buttons advance slides while on this tab.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
