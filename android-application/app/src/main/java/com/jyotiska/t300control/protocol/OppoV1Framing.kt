package com.jyotiska.t300control.protocol

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class TlPacket(
    val cmdId: Int,
    val transferId: Int,
    val payload: ByteArray
) {
    val baseCmdId: Int get() = cmdId and 0x7FFF
    val isResponse: Boolean get() = (cmdId and T300Constants.RESPONSE_FLAG) != 0

    fun encode(): ByteArray {
        val buf = ByteBuffer.allocate(5 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort((cmdId and 0xFFFF).toShort())
        buf.put((transferId and 0xFF).toByte())
        buf.putShort((payload.size and 0xFFFF).toShort())
        buf.put(payload)
        return buf.array()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TlPacket) return false
        return cmdId == other.cmdId && transferId == other.transferId && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = cmdId
        result = 31 * result + transferId
        result = 31 * result + payload.contentHashCode()
        return result
    }

    companion object {
        fun decode(raw: ByteArray): TlPacket? {
            if (raw.size < 5) return null
            val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val cmdId = buf.short.toInt() and 0xFFFF
            val transferId = buf.get().toInt() and 0xFF
            val payloadLen = buf.short.toInt() and 0xFFFF
            if (raw.size < 5 + payloadLen) return null
            val payload = raw.copyOfRange(5, 5 + payloadLen)
            return TlPacket(cmdId, transferId, payload)
        }
    }
}

object OppoV1Framing {

    fun encodeVarint(value: Int): ByteArray {
        if (value == 0) return byteArrayOf(0)
        val out = ByteArrayOutputStream(2)
        var n = value
        while (n > 0) {
            var b = n and 0x7F
            n = n ushr 7
            if (n > 0) {
                b = b or 0x80
            }
            out.write(b)
        }
        return out.toByteArray()
    }

    fun wrapFrame(innerPacket: ByteArray, isEncrypted: Boolean = false, isAck: Boolean = false): ByteArray {
        val bodyLen = 2 + innerPacket.size
        val lenBytes = encodeVarint(bodyLen)
        val fc = ((if (isEncrypted) 8 else 0) or (if (isAck) 4 else 0)).toByte()
        val out = ByteArray(1 + lenBytes.size + 2 + innerPacket.size)
        out[0] = T300Constants.SOF
        System.arraycopy(lenBytes, 0, out, 1, lenBytes.size)
        var pos = 1 + lenBytes.size
        out[pos++] = fc
        out[pos++] = 0x00
        System.arraycopy(innerPacket, 0, out, pos, innerPacket.size)
        return out
    }

    /**
     * Reads one complete OPPOv1 frame from [input], resyncing on 0xAA SOF.
     * Returns the unwrapped inner packet bytes, or null on EOF.
     */
    fun readFrame(input: InputStream): ByteArray? {
        while (true) {
            val first = input.read()
            if (first == -1) return null
            if (first.toByte() == T300Constants.SOF) break
        }

        // Decode 7-bit LE varint length
        var length = 0
        var shift = 0
        while (true) {
            val b = input.read()
            if (b == -1) return null
            length = length or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
            if (shift > 28) return null
        }

        if (length < 2 || length > 4096) return null

        val body = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(body, offset, length - offset)
            if (read == -1) return null
            offset += read
        }

        val control = body[0].toInt() and 0xFF
        val frameType = control and 0x03
        val headerSize = if (frameType != 0) 3 else 2
        if (body.size <= headerSize) return ByteArray(0)
        return body.copyOfRange(headerSize, body.size)
    }
}
