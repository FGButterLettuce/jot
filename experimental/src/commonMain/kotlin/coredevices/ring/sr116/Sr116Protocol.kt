package coredevices.ring.sr116

import kotlin.uuid.Uuid

/**
 * Wire format of the SR116 / JY-Y3 ring (JiangYun firmware family, fw 0x0098):
 * `FE FC | cmd u16 | total u16 | index u16 | len u16 | payload`, little-endian, no checksum.
 */
object Sr116Protocol {
    val SERVICE: Uuid = Uuid.parse("000056ff-0000-1000-8000-00805f9b34fb")
    val WRITE: Uuid = Uuid.parse("000033f3-0000-1000-8000-00805f9b34fb")
    val NOTIFY: Uuid = Uuid.parse("000033f4-0000-1000-8000-00805f9b34fb")
    const val MANUFACTURER_ID = 0x594A
    val NAME_PREFIXES = listOf("SR116", "JY-")

    const val HEADER_SIZE = 10
    const val OPUS_FRAME_SIZE = 40
    const val OPUS_FRAME_SAMPLES = 320
    const val SAMPLE_RATE = 16000

    object Cmd {
        const val SET_TIME = 1
        const val LIGHT = 4
        const val BATTERY = 6
        const val AUTO_HEART_RATE = 30
        const val DEVICE_INFO = 37
        const val AUDIO_STATE = 47
        const val MEMO_PACKET = 52
        const val MEMO_DELETE = 54
        const val MEMO_COUNT = 61
        const val HEARTBEAT = 62
        const val STOP_RECORDING = 63
        const val STOP_TRANSFER = 64

        /** Reboot / factory reset and unbind. Never sent. */
        val FORBIDDEN = setOf(39, 67)
    }

    object AudioState {
        const val IDLE = 0x00
        const val RECORDING = 0x10
        const val MEMO_SAVED = 0x40
    }

    fun encode(cmd: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        require(cmd !in Cmd.FORBIDDEN) { "cmd $cmd is never sent to the ring" }
        val out = ByteArray(HEADER_SIZE + payload.size)
        out[0] = 0xFE.toByte()
        out[1] = 0xFC.toByte()
        out.putU16(2, cmd)
        out.putU16(4, 1)
        out.putU16(6, 1)
        out.putU16(8, payload.size)
        payload.copyInto(out, HEADER_SIZE)
        return out
    }

    /** 6-byte little-endian local wall-clock seconds, as the ring stamps time. */
    fun localSeconds(epochSeconds: Long, utcOffsetSeconds: Int): ByteArray {
        val v = epochSeconds + utcOffsetSeconds
        return ByteArray(6) { i -> (v shr (8 * i)).toByte() }
    }

    fun setTimePayload(epochSeconds: Long, utcOffsetSeconds: Int): ByteArray =
        localSeconds(epochSeconds, utcOffsetSeconds) + byteArrayOf(0)

    /** Turns off periodic heart rate / SpO2 / temperature sampling. */
    val AUTO_HEART_RATE_OFF: ByteArray = byteArrayOf(0, 0, 23, 59, 0, 30)

    val QUERY: ByteArray = byteArrayOf(0, 0)

    fun memoDeletePayload(remaining: Int): ByteArray = ByteArray(2).also { it.putU16(0, remaining) }

    /** A memo packet payload is `u32 counter, u16 0`, then back-to-back 40-byte Opus frames. */
    fun opusFrames(packetPayload: ByteArray): List<ByteArray> {
        if (packetPayload.size < 6) return emptyList()
        val body = packetPayload.copyOfRange(6, packetPayload.size)
        return (0 until body.size / OPUS_FRAME_SIZE).map { i ->
            body.copyOfRange(i * OPUS_FRAME_SIZE, (i + 1) * OPUS_FRAME_SIZE)
        }
    }

    fun ByteArray.u16(offset: Int): Int =
        (this[offset].toInt() and 0xFF) or ((this[offset + 1].toInt() and 0xFF) shl 8)

    private fun ByteArray.putU16(offset: Int, value: Int) {
        this[offset] = value.toByte()
        this[offset + 1] = (value shr 8).toByte()
    }
}

data class Sr116Frame(val cmd: Int, val total: Int, val index: Int, val payload: ByteArray) {
    override fun equals(other: Any?): Boolean =
        other is Sr116Frame && cmd == other.cmd && total == other.total && index == other.index &&
            payload.contentEquals(other.payload)

    override fun hashCode(): Int = ((cmd * 31 + total) * 31 + index) * 31 + payload.contentHashCode()
}

/** Reassembles frames from notification chunks; a frame can span several notifications. */
class Sr116FrameDecoder {
    private var buffer = ByteArray(0)

    fun feed(chunk: ByteArray): List<Sr116Frame> {
        buffer += chunk
        val frames = mutableListOf<Sr116Frame>()
        with(Sr116Protocol) {
            while (buffer.size >= HEADER_SIZE) {
                if (buffer[0] != 0xFE.toByte() || buffer[1] != 0xFC.toByte()) {
                    buffer = ByteArray(0)
                    break
                }
                val len = buffer.u16(8)
                if (buffer.size < HEADER_SIZE + len) break
                frames += Sr116Frame(
                    cmd = buffer.u16(2),
                    total = buffer.u16(4),
                    index = buffer.u16(6),
                    payload = buffer.copyOfRange(HEADER_SIZE, HEADER_SIZE + len),
                )
                buffer = buffer.copyOfRange(HEADER_SIZE + len, buffer.size)
            }
        }
        return frames
    }

    fun reset() {
        buffer = ByteArray(0)
    }
}
