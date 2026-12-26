package io.macmedia.protocol

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class PairingTarget(
    val host: String,
    val port: Int = ProtocolConstants.DEFAULT_WS_PORT,
    val httpPort: Int = ProtocolConstants.DEFAULT_HTTP_PORT,
    val code: String? = null,
    val serverName: String = "Mac",
    val version: Int = ProtocolConstants.VERSION,
    val tlsEnabled: Boolean = false,
    val certFingerprint: String? = null
)

object PairingUriParser {
    private val FINGERPRINT_REGEX = Regex("^[0-9a-f]{64}$")

    fun normalizeFingerprint(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().lowercase().replace(":", "").replace(" ", "")
        return cleaned.takeIf { FINGERPRINT_REGEX.matches(it) }
    }

    /**
     * Parses either:
     * - macmedia://pair?host=192.168.1.42&port=8789&httpPort=8788&code=482913&name=MacBook&v=1&tls=1&fp=<64-hex>
     * - macmedia://pair?host=192.168.1.42&port=8787&httpPort=8788&code=482913&name=MacBook&v=1 (legacy ws://)
     * - http://192.168.1.42:8788/?code=482913&wsPort=8787
     */
    fun parse(raw: String): PairingTarget? {
        val trimmed = raw.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val params = parseQuery(uri.rawQuery)

        return when (uri.scheme?.lowercase()) {
            "macmedia" -> {
                val host = params["host"]?.takeIf { it.isNotBlank() } ?: return null
                val rawTlsParam = params["tls"]?.trim()
                val explicitTls = rawTlsParam == "1" || rawTlsParam.equals("true", ignoreCase = true)
                val rawFp = params["fp"]
                val fp = normalizeFingerprint(rawFp)
                // Fail closed: if TLS or a fingerprint is requested, require a valid 64-hex SHA-256 digest.
                if (explicitTls && fp == null) return null
                if (!rawFp.isNullOrBlank() && fp == null) return null
                val tlsEnabled = explicitTls || fp != null

                val defaultPort = if (tlsEnabled) ProtocolConstants.DEFAULT_WSS_PORT else ProtocolConstants.DEFAULT_WS_PORT
                val port = params["port"]?.toIntOrNull() ?: defaultPort
                val httpPort = params["httpPort"]?.toIntOrNull() ?: ProtocolConstants.DEFAULT_HTTP_PORT
                val code = params["code"]?.takeIf { it.matches(Regex("^\\d{6}$")) }
                val name = params["name"]?.takeIf { it.isNotBlank() } ?: host
                val version = params["v"]?.toIntOrNull() ?: ProtocolConstants.VERSION
                PairingTarget(
                    host = host,
                    port = port,
                    httpPort = httpPort,
                    code = code,
                    serverName = name,
                    version = version,
                    tlsEnabled = tlsEnabled,
                    certFingerprint = fp
                )
            }
            "http", "https" -> {
                val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
                val wsPort = params["wsPort"]?.toIntOrNull() ?: ProtocolConstants.DEFAULT_WS_PORT
                val httpPort = if (uri.port > 0) uri.port else ProtocolConstants.DEFAULT_HTTP_PORT
                val code = params["code"]?.takeIf { it.matches(Regex("^\\d{6}$")) }
                val fp = normalizeFingerprint(params["fp"])
                PairingTarget(
                    host = host,
                    port = wsPort,
                    httpPort = httpPort,
                    code = code,
                    serverName = host,
                    tlsEnabled = uri.scheme.equals("https", ignoreCase = true) || fp != null,
                    certFingerprint = fp
                )
            }
            else -> null
        }
    }

    private fun parseQuery(query: String?): Map<String, String> {
        if (query.isNullOrBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val key = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8.name())
            val value = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name())
            key to value
        }.toMap()
    }
}
