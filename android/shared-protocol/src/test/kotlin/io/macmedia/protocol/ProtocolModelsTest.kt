package io.macmedia.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolModelsTest {
    @Test
    fun parsesAndroidPairingUri() {
        val target = PairingUriParser.parse(
            "macmedia://pair?host=192.168.1.42&port=8787&httpPort=8788&code=482913&name=My%20MacBook&v=1"
        )
        assertNotNull(target)
        assertEquals("192.168.1.42", target?.host)
        assertEquals(8787, target?.port)
        assertEquals(8788, target?.httpPort)
        assertEquals("482913", target?.code)
        assertEquals("My MacBook", target?.serverName)
        assertFalse(target?.tlsEnabled ?: true)
        assertNull(target?.certFingerprint)
    }

    @Test
    fun parsesTlsPinnedPairingUriAndNormalizesFingerprint() {
        val fpLower = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val fpUpperColon = fpLower.uppercase().chunked(2).joinToString(":")
        val target = PairingUriParser.parse(
            "macmedia://pair?host=192.168.1.42&port=8789&httpPort=8788&code=482913&name=My%20MacBook&v=1&tls=1&fp=$fpUpperColon"
        )
        assertNotNull(target)
        assertEquals(8789, target?.port)
        assertTrue(target?.tlsEnabled == true)
        assertEquals(fpLower, target?.certFingerprint)

        // Fail closed when tls=1 is missing or has an invalid fingerprint.
        assertNull(PairingUriParser.parse("macmedia://pair?host=192.168.1.42&port=8789&code=482913&tls=1"))
        assertNull(PairingUriParser.parse("macmedia://pair?host=192.168.1.42&port=8789&code=482913&tls=1&fp=nothex"))
        assertNull(PairingUriParser.parse("macmedia://pair?host=192.168.1.42&port=8789&code=482913&fp=1234"))
    }

    @Test
    fun parsesWebRemoteUrlAsFallback() {
        val target = PairingUriParser.parse("http://100.64.10.5:8788/?code=123456&wsPort=8787")
        assertNotNull(target)
        assertEquals("100.64.10.5", target?.host)
        assertEquals(8787, target?.port)
        assertEquals("123456", target?.code)
    }

    @Test
    fun rejectsUnknownScheme() {
        assertNull(PairingUriParser.parse("ftp://example.com"))
    }

    @Test
    fun serializesMediaCommandEnvelope() {
        val env = EnvelopeFactory.mediaCommand(MediaCommandPayload(action = "SEEK_FORWARD", deltaMs = 10_000))
        val json = MacMediaJson.encodeToString(Envelope.serializer(), env)
        val decoded = MacMediaJson.decodeFromString(Envelope.serializer(), json)
        assertEquals("media.command", decoded.type)
        assertEquals(1, decoded.v)
    }

    @Test
    fun comparesSemVerAndValidatesDownloadHosts() {
        assertTrue(SemVer.parse("v0.2.0")!! > SemVer.parse("0.1.0-mvp")!!)
        assertTrue(SemVer.parse("0.1.0")!! > SemVer.parse("0.1.0-mvp")!!)
        assertTrue(SemVer.parse("2.0.0")!! > SemVer.parse("1.9.9")!!)
        assertNull(SemVer.parse("invalid"))

        assertTrue(SemVer.isAllowedDownloadUrl("https://github.com/viktor-lesyk/macmedia/releases/download/v0.2.0/macmedia-android.apk"))
        assertTrue(SemVer.isAllowedDownloadUrl("https://api.github.com/repos/viktor-lesyk/macmedia/releases/assets/123"))
        assertTrue(SemVer.isAllowedDownloadUrl("https://release-assets.githubusercontent.com/file"))
        assertFalse(SemVer.isAllowedDownloadUrl("http://github.com/file.apk"))
        assertFalse(SemVer.isAllowedDownloadUrl("https://evil.example.com/file.apk"))
    }
}
