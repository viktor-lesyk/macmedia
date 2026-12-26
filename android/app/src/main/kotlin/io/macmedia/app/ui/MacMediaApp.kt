package io.macmedia.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import io.macmedia.app.data.ConnectionStatus
import io.macmedia.app.data.RemoteRepository

private enum class NavTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    MEDIA("Media", Icons.Default.MusicNote),
    PRESENT("Present", Icons.Default.Slideshow),
    REMOTE("Remote", Icons.Default.Keyboard),
    SETTINGS("Settings", Icons.Default.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacMediaApp(
    repository: RemoteRepository,
    onPresentationTabActiveChanged: (Boolean) -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var remoteNoServerMode by rememberSaveable { mutableStateOf(false) }
    val status by repository.status.collectAsState()
    val saved by repository.saved.collectAsState()
    val error by repository.lastError.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(selectedTab) {
        onPresentationTabActiveChanged(selectedTab == NavTab.PRESENT.ordinal)
    }

    LaunchedEffect(status) {
        if (status == ConnectionStatus.AUTHENTICATED && selectedTab == NavTab.HOME.ordinal) {
            selectedTab = NavTab.MEDIA.ordinal
        }
    }

    LaunchedEffect(error) {
        if (!error.isNullOrBlank()) {
            snackbarHostState.showSnackbar(error!!)
            repository.clearError()
        }
    }

    Scaffold(
        topBar = {
            if (selectedTab != NavTab.PRESENT.ordinal) {
                TopAppBar(
                    title = {
                        val subtitle = when (status) {
                            ConnectionStatus.AUTHENTICATED -> saved.serverName.ifBlank { "Connected" }
                            ConnectionStatus.CONNECTING -> "Connecting…"
                            ConnectionStatus.PAIR_REQUIRED -> "Pair required"
                            ConnectionStatus.DISCONNECTED -> "MacMedia"
                        }
                        Text(subtitle)
                    }
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavTab.entries.forEachIndexed { idx, tab ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (NavTab.entries[selectedTab]) {
                NavTab.HOME -> HomeScreen(
                    repository = repository,
                    onOpenNoServerRemote = {
                        remoteNoServerMode = true
                        selectedTab = NavTab.REMOTE.ordinal
                    }
                )
                NavTab.MEDIA -> MediaScreen(repository)
                NavTab.PRESENT -> PresentationScreen(repository)
                NavTab.REMOTE -> ComputerRemoteScreen(
                    repository = repository,
                    noServerMode = remoteNoServerMode,
                    onNoServerModeChanged = { remoteNoServerMode = it }
                )
                NavTab.SETTINGS -> SettingsScreen(repository)
            }
        }
    }
}
