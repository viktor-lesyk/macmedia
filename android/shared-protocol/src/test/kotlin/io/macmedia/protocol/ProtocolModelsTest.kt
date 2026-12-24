package io.macmedia.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
}
