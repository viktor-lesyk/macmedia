package io.macmedia.wear

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.Executors

enum class WearHidState {
    IDLE,
    STARTING,
    READY,
    CONNECTED,
    UNSUPPORTED,
    NEEDS_PERMISSION,
    BLUETOOTH_OFF
}

/**
 * Minimal direct Bluetooth HID launcher for Wear OS "No-Server" mode.
 * If the watch firmware disables or rejects `BluetoothProfile.HID_DEVICE`,
 * reports `UNSUPPORTED` with a short plain-English message.
 */
class WearHidController(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reportMutex = Mutex()
    private val executor = Executors.newSingleThreadExecutor()
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private var hidDevice: BluetoothHidDevice? = null
    private var connectedDevice: BluetoothDevice? = null
    private var timeoutJob: Job? = null

    private val _state = MutableStateFlow(WearHidState.IDLE)
    val state: StateFlow<WearHidState> = _state.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        @SuppressLint("MissingPermission")
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            timeoutJob?.cancel()
            val device = proxy as BluetoothHidDevice
            hidDevice = device
            if (!hasBluetoothPermissions(context)) {
                _state.value = WearHidState.NEEDS_PERMISSION
                _message.value = "Allow Bluetooth permission to use No-Server mode."
                return
            }
            val sdp = BluetoothHidDeviceAppSdpSettings(
                "MacMedia Watch",
                "Direct Bluetooth Slide Remote",
                "MacMedia",
                BluetoothHidDevice.SUBCLASS1_KEYBOARD,
                HID_DESCRIPTOR
            )
            val ok = runCatching {
                device.registerApp(sdp, null, null, executor, callback)
            }.getOrDefault(false)
            if (!ok) {
                runCatching { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, device) }
                hidDevice = null
                failUnsupported()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            hidDevice = null
            connectedDevice = null
            if (_state.value != WearHidState.UNSUPPORTED) {
                _state.value = WearHidState.IDLE
            }
        }
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        @SuppressLint("MissingPermission")
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            if (registered) {
                val existing = runCatching { hidDevice?.connectedDevices?.firstOrNull() }.getOrNull()
                if (existing != null) {
                    connectedDevice = existing
                    _state.value = WearHidState.CONNECTED
                } else {
                    _state.value = WearHidState.READY
                }
                _message.value = null
            } else if (_state.value != WearHidState.UNSUPPORTED) {
                connectedDevice = null
                _state.value = WearHidState.IDLE
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedDevice = device
                    _state.value = WearHidState.CONNECTED
                    _message.value = null
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (device == null || connectedDevice?.address == device.address) {
                        connectedDevice = null
                        _state.value = if (hidDevice != null) WearHidState.READY else WearHidState.IDLE
                    }
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
            if (device == null || !hasBluetoothPermissions(context)) return
            if (type == BluetoothHidDevice.REPORT_TYPE_INPUT) {
                val empty = when (id.toInt()) {
                    REPORT_ID_KEYBOARD -> ByteArray(8)
                    REPORT_ID_CONSUMER -> ByteArray(1)
                    else -> null
                }
                if (empty != null) {
                    runCatching { hidDevice?.replyReport(device, type, id, empty) }
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) {
            if (device == null || !hasBluetoothPermissions(context)) return
            runCatching { hidDevice?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS) }
        }
    }

    fun start() {
        val bt = adapter
        if (bt == null) {
            failUnsupported()
            return
        }
        if (!hasBluetoothPermissions(context)) {
            _state.value = WearHidState.NEEDS_PERMISSION
            _message.value = "Allow Bluetooth permission to use No-Server mode."
            return
        }
        if (!bt.isEnabled) {
            _state.value = WearHidState.BLUETOOTH_OFF
            _message.value = "Turn on Bluetooth first."
            return
        }
        if (hidDevice != null) {
            _state.value = if (connectedDevice != null) WearHidState.CONNECTED else WearHidState.READY
            return
        }
        _message.value = null
        _state.value = WearHidState.STARTING
        val requested = runCatching {
            bt.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE)
        }.getOrDefault(false)
        if (!requested) {
            failUnsupported()
            return
        }
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(3_000L)
            if (_state.value == WearHidState.STARTING && hidDevice == null) {
                failUnsupported()
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        timeoutJob?.cancel()
        val device = hidDevice
        val bt = adapter
        if (hasBluetoothPermissions(context)) {
            connectedDevice?.let { runCatching { device?.disconnect(it) } }
            runCatching { device?.unregisterApp() }
        }
        if (device != null && bt != null) {
            runCatching { bt.closeProfileProxy(BluetoothProfile.HID_DEVICE, device) }
        }
        hidDevice = null
        connectedDevice = null
        _state.value = WearHidState.IDLE
        _message.value = null
    }

    fun release() {
        stop()
        scope.cancel()
        executor.shutdown()
    }

    fun sendKey(keyCode: Byte) {
        val host = connectedDevice ?: return
        val device = hidDevice ?: return
        scope.launch {
            reportMutex.withLock {
                sendReportSafe(device, host, REPORT_ID_KEYBOARD, byteArrayOf(0, 0, keyCode, 0, 0, 0, 0, 0))
                delay(25L)
                sendReportSafe(device, host, REPORT_ID_KEYBOARD, ByteArray(8))
            }
        }
    }

    fun sendPlayPause() {
        val host = connectedDevice ?: return
        val device = hidDevice ?: return
        scope.launch {
            reportMutex.withLock {
                sendReportSafe(device, host, REPORT_ID_CONSUMER, byteArrayOf(0x01))
                delay(25L)
                sendReportSafe(device, host, REPORT_ID_CONSUMER, ByteArray(1))
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun sendReportSafe(device: BluetoothHidDevice, host: BluetoothDevice, id: Int, data: ByteArray) {
        if (!hasBluetoothPermissions(context)) return
        runCatching { device.sendReport(host, id, data) }
    }

    private fun failUnsupported() {
        timeoutJob?.cancel()
        _state.value = WearHidState.UNSUPPORTED
        _message.value = UNSUPPORTED_MESSAGE
    }

    companion object {
        const val UNSUPPORTED_MESSAGE =
            "Direct Bluetooth remote isn't supported by this watch — use Mode A/B via your phone."

        const val REPORT_ID_KEYBOARD = 1
        const val REPORT_ID_CONSUMER = 2

        const val KEY_B: Byte = 0x05
        const val KEY_RIGHT: Byte = 0x4F
        const val KEY_LEFT: Byte = 0x50

        fun requiredPermissions(): Array<String> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
            } else {
                emptyArray()
            }

        fun hasBluetoothPermissions(context: Context): Boolean =
            requiredPermissions().all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }

        private val HID_DESCRIPTOR: ByteArray = intArrayOf(
            // Keyboard (ID 1)
            0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x01,
            0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00,
            0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
            0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
            0x95, 0x05, 0x75, 0x01, 0x05, 0x08, 0x19, 0x01,
            0x29, 0x05, 0x91, 0x02, 0x95, 0x01, 0x75, 0x03,
            0x91, 0x01,
            0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65,
            0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
            0xC0,
            // Consumer Control (ID 2: Play/Pause + 7-bit pad)
            0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, 0x02,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x01,
            0x09, 0xCD, 0x81, 0x02,
            0x95, 0x07, 0x81, 0x01,
            0xC0
        ).map { it.toByte() }.toByteArray()
    }
}
