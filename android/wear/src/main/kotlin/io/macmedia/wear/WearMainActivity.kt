package io.macmedia.wear

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.wear.ambient.AmbientLifecycleObserver
import androidx.wear.ambient.AmbientLifecycleObserver.AmbientDetails
import androidx.wear.ambient.AmbientLifecycleObserver.AmbientLifecycleCallback
import io.macmedia.wear.ui.WearApp
import kotlinx.coroutines.flow.MutableSharedFlow

class WearMainActivity : ComponentActivity() {
    private var isAmbient by mutableStateOf(false)
    private val rotaryEvents = MutableSharedFlow<Float>(extraBufferCapacity = 32)
    private val hardwareButtonEvents = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    @Volatile
    private var slidesArmed: Boolean = false

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            WearSessionService.start(this)
        }
    }

    private val ambientCallback = object : AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientDetails) {
            isAmbient = true
        }

        override fun onExitAmbient() {
            isAmbient = false
        }

        override fun onUpdateAmbient() = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(AmbientLifecycleObserver(this, ambientCallback))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        WearSessionService.start(this)

        val bridge = WearBridgeClient(this)
        setContent {
            WearApp(
                bridge = bridge,
                isAmbient = isAmbient,
                rotaryEvents = rotaryEvents,
                hardwareButtonEvents = hardwareButtonEvents,
                onSlidesArmedChanged = { slidesArmed = it },
                onKeepScreenOnChanged = { keepOn ->
                    runOnUiThread {
                        if (keepOn) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                    }
                },
                onEndSession = {
                    WearSessionService.stop(this)
                    finish()
                }
            )
        }
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_SCROLL && ev.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
            val delta = -ev.getAxisValue(MotionEvent.AXIS_SCROLL)
            if (delta != 0f) {
                rotaryEvents.tryEmit(delta)
                return true
            }
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (slidesArmed && event?.repeatCount == 0 &&
            (keyCode == KeyEvent.KEYCODE_STEM_1 || keyCode == KeyEvent.KEYCODE_STEM_2)
        ) {
            hardwareButtonEvents.tryEmit(keyCode)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
