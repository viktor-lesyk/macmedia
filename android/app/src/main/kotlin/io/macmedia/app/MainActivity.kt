package io.macmedia.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import io.macmedia.app.ui.MacMediaApp
import io.macmedia.app.ui.theme.MacMediaTheme
import io.macmedia.protocol.PairingUriParser

class MainActivity : ComponentActivity() {
    private var volumeKeysActive = false

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = (application as MacMediaApplication).repository

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        handleDeepLink(intent)

        setContent {
            MacMediaTheme {
                MacMediaApp(
                    repository = repo,
                    onPresentationTabActiveChanged = { active -> volumeKeysActive = active }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        val raw = intent?.dataString ?: return
        val target = PairingUriParser.parse(raw) ?: return
        val code = target.code ?: return
        val repo = (application as MacMediaApplication).repository
        repo.pairWithCode(
            host = target.host,
            port = target.port,
            httpPort = target.httpPort,
            code = code,
            tlsEnabled = target.tlsEnabled,
            certFingerprint = target.certFingerprint
        )
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val repo = (application as MacMediaApplication).repository
        if (volumeKeysActive && repo.saved.value.volumeKeysForSlides) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    repo.sendPresentationAction("NEXT_SLIDE")
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    repo.sendPresentationAction("PREV_SLIDE")
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
