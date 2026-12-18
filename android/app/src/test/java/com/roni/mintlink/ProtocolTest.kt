package com.roni.mintlink

import com.roni.mintlink.net.Protocol
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProtocolTest {

    @Test
    fun `json frame round trips`() {
        val encoded = Protocol.encodeJson(Protocol.hello("Roni Phone"))
        val frames = Protocol.Decoder().feed(encoded)
        assertEquals(1, frames.size)
        val json = (frames[0] as Protocol.Frame.Json).message
        assertEquals("hello", json.getString("t"))
        assertEquals("Roni Phone", json.getString("device"))
    }

    @Test
    fun `bangla text survives framing`() {
        val encoded = Protocol.encodeJson(Protocol.text("আসসালামু আলাইকুম"))
        val frames = Protocol.Decoder().feed(encoded)
        val json = (frames[0] as Protocol.Frame.Json).message
        assertEquals("আসসালামু আলাইকুম", json.getString("text"))
    }

    @Test
    fun `decoder handles split and joined frames`() {
        val first = Protocol.encodeJson(Protocol.ping(42))
        val second = Protocol.encodeData(byteArrayOf(1, 2, 3, 4, 5))
        val joined = first + second
        val decoder = Protocol.Decoder()
        val part1 = decoder.feed(joined, 0, 3)
        assertTrue(part1.isEmpty())
        val rest = decoder.feed(joined, 3, joined.size - 3)
        assertEquals(2, rest.size)
        assertEquals("ping", (rest[0] as Protocol.Frame.Json).message.getString("t"))
        assertTrue((rest[1] as Protocol.Frame.Data).bytes.contentEquals(byteArrayOf(1, 2, 3, 4, 5)))
    }

    @Test
    fun `video frame header parses`() {
        val header = JSONObject().put("w", 1440).put("h", 810).put("seq", 7).toString()
            .toByteArray(Charsets.UTF_8)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
        val payload = ByteArray(1 + 2 + header.size + jpeg.size)
        payload[0] = 'V'.code.toByte()
        payload[1] = (header.size shr 8).toByte()
        payload[2] = header.size.toByte()
        header.copyInto(payload, 3)
        jpeg.copyInto(payload, 3 + header.size)
        val frame = ByteArray(4 + payload.size)
        frame[3] = payload.size.toByte()
        payload.copyInto(frame, 4)

        val frames = Protocol.Decoder().feed(frame)
        val video = frames[0] as Protocol.Frame.Video
        assertEquals(1440, video.width)
        assertEquals(810, video.height)
        assertEquals(7L, video.seq)
        assertTrue(video.jpeg.contentEquals(jpeg))
    }

    @Test
    fun `oversized frame is rejected`() {
        val header = byteArrayOf(0x7F, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())
        try {
            Protocol.Decoder().feed(header)
            fail("Expected ProtocolException")
        } catch (expected: Protocol.ProtocolException) {
            // expected
        }
    }

    @Test
    fun `fingerprint code format`() {
        val code = Protocol.fingerprintCode(byteArrayOf(1, 2, 3, 4, 5))
        assertTrue(code.matches(Regex("[0-9A-F]{4}-[0-9A-F]{4}")))
        // Stable for the same certificate.
        assertEquals(code, Protocol.fingerprintCode(byteArrayOf(1, 2, 3, 4, 5)))
    }

    @Test
    fun `dangerous action carries confirm flag only when asked`() {
        assertTrue(!Protocol.action("shutdown").has("confirm"))
        assertTrue(Protocol.action("shutdown", confirm = true).getBoolean("confirm"))
    }

    @Test
    fun `stream settings are clamped to protocol ranges`() {
        val msg = Protocol.stream(true, quality = 200, fps = 99, scale = 5.0)
        assertEquals(92, msg.getInt("quality"))
        assertEquals(30, msg.getInt("fps"))
        assertEquals(1.0, msg.getDouble("scale"), 0.001)
    }

    @Test
    fun `pointer coordinates are clamped`() {
        val msg = Protocol.pointer("click", 1.5, -0.2)
        assertEquals(1.0, msg.getDouble("x"), 0.001)
        assertEquals(0.0, msg.getDouble("y"), 0.001)
    }
}
