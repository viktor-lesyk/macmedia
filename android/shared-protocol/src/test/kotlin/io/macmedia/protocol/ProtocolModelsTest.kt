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

    @Test
    fun encodesAndParsesWearCommandsAndCompactState() {
        assertEquals("PLAY_PAUSE", WearCommandCodec.encode("PLAY_PAUSE"))
        assertEquals("SEEK_FORWARD:10000", WearCommandCodec.encode("SEEK_FORWARD", 10_000L))
        assertEquals("SEEK_TO:45000", WearCommandCodec.encode("SEEK_TO", 45_000L))
        assertEquals("SET_VOLUME:65", WearCommandCodec.encode("SET_VOLUME", 65L))

        assertEquals("PLAY_PAUSE" to null, WearCommandCodec.parse("PLAY_PAUSE"))
        assertEquals("SEEK_FORWARD" to 10_000L, WearCommandCodec.parse("SEEK_FORWARD:10000"))
        assertEquals("SEEK_TO" to 45_000L, WearCommandCodec.parse("SEEK_TO:45000"))
        assertEquals("SET_VOLUME" to 65L, WearCommandCodec.parse("SET_VOLUME:65"))
        assertEquals("SET_VOLUME" to null, WearCommandCodec.parse("SET_VOLUME:bad"))

        assertEquals("MOVE_CURSOR:12,-7", WearCommandCodec.encodeCursorMove(12, -7))
        assertEquals(12 to -7, WearCommandCodec.parseCursorMove("MOVE_CURSOR:12,-7"))
        assertEquals(0 to 0, WearCommandCodec.parseCursorMove("MOVE_CURSOR:0,0"))
        assertNull(WearCommandCodec.parseCursorMove("MOVE_CURSOR:12"))
        assertNull(WearCommandCodec.parseCursorMove("MOVE_CURSOR:a,b"))
        assertNull(WearCommandCodec.parseCursorMove("LEFT_CLICK"))

        val state = WearCompactState(
            connected = true,
            serverName = "MacBook",
            title = "Long Demo Video",
            appName = "Chrome",
            isPlaying = true,
            systemVolume = 42,
            muted = false,
            positionMs = 15_000L,
            durationMs = 180_000L,
            stateUpdatedAtMs = 1_700_000_000_000L,
            activePresentationApp = "Google Slides",
            activePresentationTitle = "Q4 Deck",
            currentSlide = 3,
            totalSlides = 12,
            inSlideshow = true,
            artworkBase64 = "aGVsbG8="
        )
        val encoded = MacMediaJson.encodeToString(WearCompactState.serializer(), state)
        val decoded = MacMediaJson.decodeFromString(WearCompactState.serializer(), encoded)
        assertEquals(state, decoded)
    }
}
