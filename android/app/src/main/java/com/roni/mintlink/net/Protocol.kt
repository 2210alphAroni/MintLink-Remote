package com.roni.mintlink.net

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/**
 * Wire protocol v1 (see docs/PROTOCOL.md). Pure JVM code so it can be
 * unit-tested without a device.
 *
 * Frame: [4-byte big-endian payload length][payload]
 * Payload byte 0: 'J' JSON control, 'V' video frame, 'D' file data chunk.
 */
object Protocol {
    const val PORT = 47820
    const val DISCOVERY_PORT = 47821
    const val DISCOVERY_MAGIC = "MINTLINK_DISCOVER_V1"
    const val MAX_FRAME_BYTES = 16 * 1024 * 1024
    const val MAX_FILE_BYTES = 200L * 1024 * 1024
    const val APP_VERSION = "1.0.0"

    sealed interface Frame {
        data class Json(val message: JSONObject) : Frame
        data class Video(val width: Int, val height: Int, val seq: Long, val jpeg: ByteArray) : Frame {
            override fun equals(other: Any?): Boolean =
                other is Video && width == other.width && height == other.height &&
                    seq == other.seq && jpeg.contentEquals(other.jpeg)

            override fun hashCode(): Int =
                31 * (31 * (31 * width + height) + seq.hashCode()) + jpeg.contentHashCode()
        }

        data class Data(val bytes: ByteArray) : Frame {
            override fun equals(other: Any?): Boolean =
                other is Data && bytes.contentEquals(other.bytes)

            override fun hashCode(): Int = bytes.contentHashCode()
        }
    }

    fun encodeJson(message: JSONObject): ByteArray {
        val body = message.toString().toByteArray(Charsets.UTF_8)
        val payload = ByteArray(1 + body.size)
        payload[0] = 'J'.code.toByte()
        body.copyInto(payload, 1)
        return wrap(payload)
    }

    fun encodeData(chunk: ByteArray, offset: Int = 0, length: Int = chunk.size): ByteArray {
        val payload = ByteArray(1 + length)
        payload[0] = 'D'.code.toByte()
        chunk.copyInto(payload, 1, offset, offset + length)
        return wrap(payload)
    }

    private fun wrap(payload: ByteArray): ByteArray {
        require(payload.size <= MAX_FRAME_BYTES) { "Frame too large" }
        val out = ByteArray(4 + payload.size)
        out[0] = (payload.size ushr 24).toByte()
        out[1] = (payload.size ushr 16).toByte()
        out[2] = (payload.size ushr 8).toByte()
        out[3] = payload.size.toByte()
        payload.copyInto(out, 4)
        return out
    }

    /** Incremental decoder: feed socket bytes, get complete frames back. */
    class Decoder {
        private val buffer = ByteArrayOutputStream()
        private var expected = -1

        fun feed(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): List<Frame> {
            buffer.write(bytes, offset, length)
            val frames = mutableListOf<Frame>()
            while (true) {
                val data = buffer.toByteArray()
                if (expected < 0) {
                    if (data.size < 4) break
                    expected = ((data[0].toInt() and 0xFF) shl 24) or
                        ((data[1].toInt() and 0xFF) shl 16) or
                        ((data[2].toInt() and 0xFF) shl 8) or
                        (data[3].toInt() and 0xFF)
                    if (expected <= 0 || expected > MAX_FRAME_BYTES) {
                        throw ProtocolException("Bad frame length: $expected")
                    }
                }
                if (data.size < 4 + expected) break
                val payload = data.copyOfRange(4, 4 + expected)
                val rest = data.copyOfRange(4 + expected, data.size)
                buffer.reset()
                buffer.write(rest)
                expected = -1
                frames += decodePayload(payload)
            }
            return frames
        }

        private fun decodePayload(payload: ByteArray): Frame = when (payload[0].toInt().toChar()) {
            'J' -> Frame.Json(JSONObject(String(payload, 1, payload.size - 1, Charsets.UTF_8)))
            'D' -> Frame.Data(payload.copyOfRange(1, payload.size))
            'V' -> {
                if (payload.size < 3) throw ProtocolException("Short video frame")
                val headerLen = ((payload[1].toInt() and 0xFF) shl 8) or (payload[2].toInt() and 0xFF)
                if (payload.size < 3 + headerLen) throw ProtocolException("Short video header")
                val header = JSONObject(String(payload, 3, headerLen, Charsets.UTF_8))
                Frame.Video(
                    width = header.optInt("w"),
                    height = header.optInt("h"),
                    seq = header.optLong("seq"),
                    jpeg = payload.copyOfRange(3 + headerLen, payload.size),
                )
            }
            else -> throw ProtocolException("Unknown frame type")
        }
    }

    class ProtocolException(message: String) : Exception(message)

    /** Short fingerprint code shown on both screens, e.g. "AB12-CD34". */
    fun fingerprintCode(certDer: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certDer)
        val hex = digest.take(4).joinToString("") { "%02X".format(it) }
        return hex.substring(0, 4) + "-" + hex.substring(4, 8)
    }

    // ---- Message builders -------------------------------------------------

    fun hello(deviceName: String): JSONObject = JSONObject()
        .put("t", "hello").put("device", deviceName).put("app", APP_VERSION)

    fun pair(code: String, deviceName: String): JSONObject = JSONObject()
        .put("t", "pair").put("code", code).put("device", deviceName)

    fun auth(token: String, deviceName: String): JSONObject = JSONObject()
        .put("t", "auth").put("token", token).put("device", deviceName)

    fun stream(on: Boolean, quality: Int, fps: Int, scale: Double): JSONObject = JSONObject()
        .put("t", "stream").put("on", on)
        .put("quality", quality.coerceIn(30, 92))
        .put("fps", fps.coerceIn(1, 30))
        .put("scale", scale.coerceIn(0.4, 1.0))

    fun pointer(action: String, x: Double, y: Double): JSONObject = JSONObject()
        .put("t", "pointer").put("action", action)
        .put("x", x.coerceIn(0.0, 1.0)).put("y", y.coerceIn(0.0, 1.0))

    fun pointerRel(dx: Int, dy: Int): JSONObject = JSONObject()
        .put("t", "pointer_rel").put("dx", dx).put("dy", dy)

    fun scroll(dy: Int, x: Double? = null, y: Double? = null): JSONObject {
        val msg = JSONObject().put("t", "scroll").put("dy", dy)
        if (x != null && y != null) {
            msg.put("x", x.coerceIn(0.0, 1.0)).put("y", y.coerceIn(0.0, 1.0))
        }
        return msg
    }

    fun key(combo: String): JSONObject = JSONObject().put("t", "key").put("key", combo)

    fun text(text: String): JSONObject = JSONObject().put("t", "text").put("text", text)

    fun clipboardSet(text: String): JSONObject =
        JSONObject().put("t", "clipboard_set").put("text", text)

    fun clipboardGet(): JSONObject = JSONObject().put("t", "clipboard_get")

    fun action(name: String, confirm: Boolean = false): JSONObject {
        val msg = JSONObject().put("t", "action").put("name", name)
        if (confirm) msg.put("confirm", true)
        return msg
    }

    fun ping(ts: Long): JSONObject = JSONObject().put("t", "ping").put("ts", ts)

    fun bye(): JSONObject = JSONObject().put("t", "bye")

    fun fileBegin(id: String, name: String, size: Long): JSONObject = JSONObject()
        .put("t", "file_begin").put("id", id).put("name", name).put("size", size)

    fun fileEnd(id: String): JSONObject = JSONObject().put("t", "file_end").put("id", id)

    fun listShared(): JSONObject = JSONObject().put("t", "list_shared")

    fun download(name: String): JSONObject = JSONObject().put("t", "download").put("name", name)
}
