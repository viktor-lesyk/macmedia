package io.macmedia.protocol

import java.net.URI

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val isPreRelease: Boolean = false
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        if (isPreRelease != other.isPreRelease) {
            return if (isPreRelease) -1 else 1
        }
        return 0
    }

    companion object {
        fun parse(raw: String): SemVer? {
            var cleaned = raw.trim().removePrefix("v").removePrefix("V")
            val plusIdx = cleaned.indexOf('+')
            if (plusIdx >= 0) cleaned = cleaned.substring(0, plusIdx)
            val dashIdx = cleaned.indexOf('-')
            val isPre = dashIdx >= 0
            val core = if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned
            val parts = core.split('.')
            if (parts.size !in 2..3) return null
            val maj = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val min = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val pat = if (parts.size == 3) parts[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null else 0
            return SemVer(maj, min, pat, isPre)
        }

        fun isAllowedDownloadUrl(rawUrl: String): Boolean {
            val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase() ?: return false
            return host == "github.com" ||
                host == "api.github.com" ||
                host.endsWith(".githubusercontent.com")
        }
    }
}
