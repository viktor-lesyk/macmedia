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
    val version: Int = ProtocolConstants.VERSION
)

object PairingUriParser {
    /**
     * Parses either:
     * - macmedia://pair?host=192.168.1.42&port=8787&httpPort=8788&code=482913&name=MacBook&v=1
     * - http://192.168.1.42:8788/?code=482913&wsPort=8787
     */
    fun parse(raw: String): PairingTarget? {
        val trimmed = raw.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val params = parseQuery(uri.rawQuery)

        return when (uri.scheme?.lowercase()) {
            "macmedia" -> {
                val host = params["host"]?.takeIf { it.isNotBlank() } ?: return null
                val port = params["port"]?.toIntOrNull() ?: ProtocolConstants.DEFAULT_WS_PORT
                val httpPort = params["httpPort"]?.toIntOrNull() ?: ProtocolConstants.DEFAULT_HTTP_PORT
                val code = params["code"]?.takeIf { it.matches(Regex("^\\d{6}$")) }
                val name = params["name"]?.takeIf { it.isNotBlank() } ?: host
                val version = params["v"]?.toIntOrNull() ?: ProtocolConstants.VERSION
                PairingTarget(host = host, port = port, httpPort = httpPort, code = code, serverName = name, version = version)
            }
            "http", "https" -> {
                val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
                val wsPort = params["wsPort"]?.toIntOrNull() ?: ProtocolConstants.DEFAULT_WS_PORT
                val httpPort = if (uri.port > 0) uri.port else ProtocolConstants.DEFAULT_HTTP_PORT
                val code = params["code"]?.takeIf { it.matches(Regex("^\\d{6}$")) }
                PairingTarget(host = host, port = wsPort, httpPort = httpPort, code = code, serverName = host)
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
