package io.macmedia.app.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import io.macmedia.protocol.PairingUriParser
import io.macmedia.protocol.ProtocolConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DiscoveredMac(
    val serviceName: String,
    val displayName: String,
    val host: String,
    val port: Int,
    val httpPort: Int,
    val tlsEnabled: Boolean = false,
    val certFingerprint: String? = null
)

class MacDiscovery(context: Context) {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private val _discovered = MutableStateFlow<List<DiscoveredMac>>(emptyList())
    val discovered: StateFlow<List<DiscoveredMac>> = _discovered.asStateFlow()

    fun start() {
        if (discoveryListener != null) return
        runCatching {
            multicastLock = wifiManager.createMulticastLock("macmedia_mdns").apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                resolveService(serviceInfo)
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _discovered.value = _discovered.value.filterNot { it.serviceName == serviceInfo.serviceName }
            }
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                stop()
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                stop()
            }
        }

        discoveryListener = listener
        runCatching {
            nsdManager.discoverServices(ProtocolConstants.BONJOUR_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveService(serviceInfo: NsdServiceInfo) {
        runCatching {
            nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress ?: return
                    val httpPort = info.attributes["httpPort"]
                        ?.let { String(it, Charsets.UTF_8).toIntOrNull() }
                        ?: ProtocolConstants.DEFAULT_HTTP_PORT
                    val displayName = info.attributes["name"]
                        ?.let { String(it, Charsets.UTF_8) }
                        ?: info.serviceName
                    val tlsFlag = info.attributes["tls"]
                        ?.let { String(it, Charsets.UTF_8) } == "1"
                    val fp = info.attributes["fp"]
                        ?.let { PairingUriParser.normalizeFingerprint(String(it, Charsets.UTF_8)) }
                    val wssPort = info.attributes["wssPort"]
                        ?.let { String(it, Charsets.UTF_8).toIntOrNull() }
                    val useTls = tlsFlag && fp != null

                    val mac = DiscoveredMac(
                        serviceName = info.serviceName,
                        displayName = displayName,
                        host = host,
                        port = if (useTls) (wssPort ?: info.port) else info.port,
                        httpPort = httpPort,
                        tlsEnabled = useTls,
                        certFingerprint = if (useTls) fp else null
                    )
                    val others = _discovered.value.filterNot { it.serviceName == mac.serviceName }
                    _discovered.value = (others + mac).sortedBy { it.displayName }
                }
            })
        }
    }

    fun stop() {
        discoveryListener?.let { runCatching { nsdManager.stopServiceDiscovery(it) } }
        discoveryListener = null
        multicastLock?.let { if (it.isHeld) runCatching { it.release() } }
        multicastLock = null
    }
}
