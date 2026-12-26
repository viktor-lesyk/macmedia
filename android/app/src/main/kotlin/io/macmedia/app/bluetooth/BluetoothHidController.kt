package io.macmedia.app.bluetooth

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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.Executors

enum class HidConnectionState {
    IDLE,
    NEEDS_PERMISSION,
    BLUETOOTH_OFF,
    UNSUPPORTED,
    REGISTERING,
    READY,
    CONNECTING,
    CONNECTED
}

data class BondedHost(
    val address: String,
    val name: String
)

/**
 * Lightweight "No-Server" Bluetooth HID peripheral controller (API 28+).
 * Exposes a composite Keyboard (ID 1) + Consumer Control (ID 2) + Mouse (ID 3) descriptor
 * so the phone can control slides, media/volume, and pointer on any laptop with nothing installed.
 */
class BluetoothHidController(
    private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reportMutex = Mutex()
    private val executor = Executors.newSingleThreadExecutor()
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private var hidDevice: BluetoothHidDevice? = null
    private var connectedDevice: BluetoothDevice? = null

    private val _state = MutableStateFlow(HidConnectionState.IDLE)
    val state: StateFlow<HidConnectionState> = _state.asStateFlow()

    private val _connectedName = MutableStateFlow<String?>(null)
    val connectedName: StateFlow<String?> = _connectedName.asStateFlow()

    private val _bondedHosts = MutableStateFlow<List<BondedHost>>(emptyList())
    val bondedHosts: StateFlow<List<BondedHost>> = _bondedHosts.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        @SuppressLint("MissingPermission")
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            val device = proxy as BluetoothHidDevice
            hidDevice = device
            if (!hasBluetoothPermissions(context)) {
                _state.value = HidConnectionState.NEEDS_PERMISSION
                return
            }
            val sdp = BluetoothHidDeviceAppSdpSettings(
                "MacMedia Remote",
                "Wireless Slide, Media & Pointer Remote",
                "MacMedia",
                BluetoothHidDevice.SUBCLASS1_COMBO,
                COMPOSITE_HID_DESCRIPTOR
            )
            val registered = runCatching {
                device.registerApp(sdp, null, null, executor, hidCallback)
            }.getOrDefault(false)
            if (!registered) {
                runCatching { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, device) }
                hidDevice = null
                _state.value = HidConnectionState.UNSUPPORTED
                _message.value = "Could not register Bluetooth remote profile on this phone."
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            hidDevice = null
            connectedDevice = null
            _connectedName.value = null
            _state.value = HidConnectionState.IDLE
        }
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        @SuppressLint("MissingPermission")
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            if (registered) {
                refreshBondedDevices()
                if (connectedDevice == null) {
                    val alreadyConnected = runCatching { hidDevice?.connectedDevices?.firstOrNull() }.getOrNull()
                    if (alreadyConnected != null) {
                        connectedDevice = alreadyConnected
                        _connectedName.value = safeDeviceName(alreadyConnected)
                        _state.value = HidConnectionState.CONNECTED
                    } else {
                        _state.value = HidConnectionState.READY
                    }
                }
                _message.value = null
            } else {
                connectedDevice = null
                _connectedName.value = null
                if (_state.value != HidConnectionState.UNSUPPORTED) {
                    _state.value = HidConnectionState.IDLE
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedDevice = device
                    _connectedName.value = device?.let(::safeDeviceName)
                    _state.value = HidConnectionState.CONNECTED
                    _message.value = null
                }
                BluetoothProfile.STATE_CONNECTING -> {
                    _state.value = HidConnectionState.CONNECTING
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (device == null || connectedDevice?.address == device.address) {
                        connectedDevice = null
                        _connectedName.value = null
                        _state.value = if (hidDevice != null) HidConnectionState.READY else HidConnectionState.IDLE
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
                    REPORT_ID_MOUSE -> ByteArray(4)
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
        _message.value = null
        val bt = adapter
        if (bt == null) {
            _state.value = HidConnectionState.UNSUPPORTED
            _message.value = "Bluetooth is not available on this device."
            return
        }
        if (!hasBluetoothPermissions(context)) {
            _state.value = HidConnectionState.NEEDS_PERMISSION
            return
        }
        if (!bt.isEnabled) {
            _state.value = HidConnectionState.BLUETOOTH_OFF
            return
        }
        refreshBondedDevices()
        if (hidDevice != null) {
            _state.value = if (connectedDevice != null) HidConnectionState.CONNECTED else HidConnectionState.READY
            return
        }
        _state.value = HidConnectionState.REGISTERING
        val requested = runCatching {
            bt.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE)
        }.getOrDefault(false)
        if (!requested) {
            _state.value = HidConnectionState.UNSUPPORTED
            _message.value = "Bluetooth HID peripheral mode isn't supported on this device."
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        val device = hidDevice
        val bt = adapter
        if (hasBluetoothPermissions(context)) {
            connectedDevice?.let { host -> runCatching { device?.disconnect(host) } }
            runCatching { device?.unregisterApp() }
        }
        if (device != null && bt != null) {
            runCatching { bt.closeProfileProxy(BluetoothProfile.HID_DEVICE, device) }
        }
        hidDevice = null
        connectedDevice = null
        _connectedName.value = null
        _state.value = HidConnectionState.IDLE
    }

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        val bt = adapter ?: return
        if (!hasBluetoothPermissions(context)) return
        val hosts = runCatching {
            bt.bondedDevices.orEmpty()
                .map { BondedHost(address = it.address, name = safeDeviceName(it)) }
                .sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
        _bondedHosts.value = hosts
    }

    @SuppressLint("MissingPermission")
    fun connectToHost(address: String) {
        val bt = adapter ?: return
        val device = hidDevice ?: run {
            start()
            return
        }
        if (!hasBluetoothPermissions(context)) {
            _state.value = HidConnectionState.NEEDS_PERMISSION
            return
        }
        val target = runCatching { bt.getRemoteDevice(address) }.getOrNull() ?: return
        _state.value = HidConnectionState.CONNECTING
        val ok = runCatching { device.connect(target) }.getOrDefault(false)
        if (!ok) {
            _state.value = HidConnectionState.READY
            _message.value = "Could not connect to ${safeDeviceName(target)}. Pair it in Bluetooth settings first."
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectHost() {
        val host = connectedDevice ?: return
        if (!hasBluetoothPermissions(context)) return
        runCatching { hidDevice?.disconnect(host) }
    }

    fun sendKey(keyCode: Byte, modifier: Byte = 0) {
        val host = connectedDevice ?: return
        val device = hidDevice ?: return
        scope.launch {
            reportMutex.withLock {
                sendReportSafe(device, host, REPORT_ID_KEYBOARD, byteArrayOf(modifier, 0, keyCode, 0, 0, 0, 0, 0))
                delay(25L)
                sendReportSafe(device, host, REPORT_ID_KEYBOARD, ByteArray(8))
            }
        }
    }

    fun sendConsumer(mask: Byte) {
        val host = connectedDevice ?: return
        val device = hidDevice ?: return
        scope.launch {
            reportMutex.withLock {
                sendReportSafe(device, host, REPORT_ID_CONSUMER, byteArrayOf(mask))
                delay(25L)
                sendReportSafe(device, host, REPORT_ID_CONSUMER, ByteArray(1))
            }
        }
    }

    fun moveMouse(dx: Int, dy: Int, wheel: Int = 0) {
        val host = connectedDevice ?: return
        val device = hidDevice ?: return
        val rx = dx.coerceIn(-127, 127).toByte()
        val ry = dy.coerceIn(-127, 127).toByte()
        val rw = wheel.coerceIn(-127, 127).toByte()
        if (rx.toInt() == 0 && ry.toInt() == 0 && rw.toInt() == 0) return
        scope.launch {
            reportMutex.withLock {
                sendReportSafe(device, host, REPORT_ID_MOUSE, byteArrayOf(0, rx, ry, rw))
            }
        }
    }

    fun clickMouse(buttonMask: Byte = MOUSE_LEFT) {
        val host = connectedDevice ?: return
        val device = hidDevice ?: return
        scope.launch {
            reportMutex.withLock {
                sendReportSafe(device, host, REPORT_ID_MOUSE, byteArrayOf(buttonMask, 0, 0, 0))
                delay(25L)
                sendReportSafe(device, host, REPORT_ID_MOUSE, ByteArray(4))
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun sendReportSafe(device: BluetoothHidDevice, host: BluetoothDevice, reportId: Int, data: ByteArray) {
        if (!hasBluetoothPermissions(context)) return
        runCatching { device.sendReport(host, reportId, data) }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String =
        runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: device.address

    companion object {
        const val REPORT_ID_KEYBOARD = 1
        const val REPORT_ID_CONSUMER = 2
        const val REPORT_ID_MOUSE = 3

        // Keyboard modifiers
        const val MOD_LEFT_SHIFT: Byte = 0x02
        const val MOD_LEFT_GUI: Byte = 0x08 // Command on macOS, Win on Windows

        // USB HID Keyboard/Keypad usage IDs
        const val KEY_B: Byte = 0x05
        const val KEY_ENTER: Byte = 0x28
        const val KEY_ESCAPE: Byte = 0x29
        const val KEY_SPACE: Byte = 0x2C
        const val KEY_F5: Byte = 0x3E
        const val KEY_RIGHT: Byte = 0x4F
        const val KEY_LEFT: Byte = 0x50

        // Consumer Control bitmasks (Report ID 2)
        const val MEDIA_PLAY_PAUSE: Byte = 0x01
        const val MEDIA_NEXT: Byte = 0x02
        const val MEDIA_PREV: Byte = 0x04
        const val MEDIA_VOL_UP: Byte = 0x08
        const val MEDIA_VOL_DOWN: Byte = 0x10
        const val MEDIA_MUTE: Byte = 0x20

        // Mouse button bitmasks (Report ID 3)
        const val MOUSE_LEFT: Byte = 0x01
        const val MOUSE_RIGHT: Byte = 0x02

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

        // Composite USB HID report descriptor:
        // - Report ID 1: Keyboard (1 modifier + 1 reserved + 6 keycodes; 5 LED bits + 3 pad output)
        // - Report ID 2: Consumer Control (Play/Pause, Next, Prev, Vol+, Vol-, Mute, Stop + 1 pad)
        // - Report ID 3: Mouse (3 buttons + 5 pad, relative X, Y, Wheel)
        val COMPOSITE_HID_DESCRIPTOR: ByteArray = intArrayOf(
            // Keyboard (ID 1)
            0x05, 0x01, // Usage Page (Generic Desktop)
            0x09, 0x06, // Usage (Keyboard)
            0xA1, 0x01, // Collection (Application)
            0x85, 0x01, //   Report ID (1)
            0x05, 0x07, //   Usage Page (Keyboard/Keypad)
            0x19, 0xE0, //   Usage Minimum (Left Control)
            0x29, 0xE7, //   Usage Maximum (Right GUI)
            0x15, 0x00, //   Logical Minimum (0)
            0x25, 0x01, //   Logical Maximum (1)
            0x75, 0x01, //   Report Size (1)
            0x95, 0x08, //   Report Count (8)
            0x81, 0x02, //   Input (Data, Variable, Absolute) - modifiers
            0x95, 0x01, //   Report Count (1)
            0x75, 0x08, //   Report Size (8)
            0x81, 0x01, //   Input (Constant) - reserved
            0x95, 0x05, //   Report Count (5)
            0x75, 0x01, //   Report Size (1)
            0x05, 0x08, //   Usage Page (LEDs)
            0x19, 0x01, //   Usage Minimum (Num Lock)
            0x29, 0x05, //   Usage Maximum (Kana)
            0x91, 0x02, //   Output (Data, Variable, Absolute) - LEDs
            0x95, 0x01, //   Report Count (1)
            0x75, 0x03, //   Report Size (3)
            0x91, 0x01, //   Output (Constant) - LED padding
            0x95, 0x06, //   Report Count (6)
            0x75, 0x08, //   Report Size (8)
            0x15, 0x00, //   Logical Minimum (0)
            0x25, 0x65, //   Logical Maximum (101)
            0x05, 0x07, //   Usage Page (Keyboard/Keypad)
            0x19, 0x00, //   Usage Minimum (0)
            0x29, 0x65, //   Usage Maximum (101)
            0x81, 0x00, //   Input (Data, Array) - keys
            0xC0,       // End Collection

            // Consumer Control (ID 2)
            0x05, 0x0C, // Usage Page (Consumer)
            0x09, 0x01, // Usage (Consumer Control)
            0xA1, 0x01, // Collection (Application)
            0x85, 0x02, //   Report ID (2)
            0x15, 0x00, //   Logical Minimum (0)
            0x25, 0x01, //   Logical Maximum (1)
            0x75, 0x01, //   Report Size (1)
            0x95, 0x07, //   Report Count (7)
            0x09, 0xCD, //   Usage (Play/Pause)          bit 0 (0x01)
            0x09, 0xB5, //   Usage (Scan Next Track)     bit 1 (0x02)
            0x09, 0xB6, //   Usage (Scan Previous Track) bit 2 (0x04)
            0x09, 0xE9, //   Usage (Volume Increment)    bit 3 (0x08)
            0x09, 0xEA, //   Usage (Volume Decrement)    bit 4 (0x10)
            0x09, 0xE2, //   Usage (Mute)                bit 5 (0x20)
            0x09, 0xB7, //   Usage (Stop)                bit 6 (0x40)
            0x81, 0x02, //   Input (Data, Variable, Absolute)
            0x95, 0x01, //   Report Count (1)
            0x81, 0x01, //   Input (Constant) - 1-bit padding
            0xC0,       // End Collection

            // Mouse (ID 3)
            0x05, 0x01, // Usage Page (Generic Desktop)
            0x09, 0x02, // Usage (Mouse)
            0xA1, 0x01, // Collection (Application)
            0x85, 0x03, //   Report ID (3)
            0x09, 0x01, //   Usage (Pointer)
            0xA1, 0x00, //   Collection (Physical)
            0x05, 0x09, //     Usage Page (Button)
            0x19, 0x01, //     Usage Minimum (Button 1)
            0x29, 0x03, //     Usage Maximum (Button 3)
            0x15, 0x00, //     Logical Minimum (0)
            0x25, 0x01, //     Logical Maximum (1)
            0x95, 0x03, //     Report Count (3)
            0x75, 0x01, //     Report Size (1)
            0x81, 0x02, //     Input (Data, Variable, Absolute) - 3 buttons
            0x95, 0x01, //     Report Count (1)
            0x75, 0x05, //     Report Size (5)
            0x81, 0x01, //     Input (Constant) - 5-bit padding
            0x05, 0x01, //     Usage Page (Generic Desktop)
            0x09, 0x30, //     Usage (X)
            0x09, 0x31, //     Usage (Y)
            0x09, 0x38, //     Usage (Wheel)
            0x15, 0x81, //     Logical Minimum (-127)
            0x25, 0x7F, //     Logical Maximum (127)
            0x75, 0x08, //     Report Size (8)
            0x95, 0x03, //     Report Count (3)
            0x81, 0x06, //     Input (Data, Variable, Relative) - X, Y, Wheel
            0xC0,       //   End Collection (Physical)
            0xC0        // End Collection (Application)
        ).map { it.toByte() }.toByteArray()
    }
}
