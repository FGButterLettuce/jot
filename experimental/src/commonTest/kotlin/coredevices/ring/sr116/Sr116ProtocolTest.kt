package coredevices.ring.sr116

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class Sr116ProtocolTest {
    private fun hex(s: String): ByteArray =
        s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun encodesHeaderLittleEndian() {
        assertContentEquals(hex("FEFC 0700 0100 0100 0000"), Sr116Protocol.encode(7))
        assertContentEquals(hex("FEFC 3600 0100 0100 0200 0300"), Sr116Protocol.encode(54, Sr116Protocol.memoDeletePayload(3)))
    }

    @Test
    fun refusesResetAndUnbind() {
        assertFailsWith<IllegalArgumentException> { Sr116Protocol.encode(39) }
        assertFailsWith<IllegalArgumentException> { Sr116Protocol.encode(67) }
    }

    @Test
    fun decodesKnownHeartRateFrame() {
        val frames = Sr116FrameDecoder().feed(hex("FEFC 0B00 0100 0100 0700 29FA656900 00 5F"))
        assertEquals(1, frames.size)
        assertEquals(11, frames[0].cmd)
        assertEquals(0x5F, frames[0].payload.last().toInt())
    }

    @Test
    fun reassemblesFramesSplitAcrossNotifications() {
        val decoder = Sr116FrameDecoder()
        val bytes = Sr116Protocol.encode(47, byteArrayOf(0x40, 0)) + Sr116Protocol.encode(61, byteArrayOf(2, 0))
        assertTrue(decoder.feed(bytes.copyOfRange(0, 7)).isEmpty())
        val frames = decoder.feed(bytes.copyOfRange(7, bytes.size))
        assertEquals(listOf(47, 61), frames.map { it.cmd })
        assertContentEquals(byteArrayOf(0x40, 0), frames[0].payload)
    }

    @Test
    fun dropsBytesThatAreNotAFrame() {
        val decoder = Sr116FrameDecoder()
        assertTrue(decoder.feed(hex("0102030405060708090A0B")).isEmpty())
        assertEquals(listOf(62), decoder.feed(Sr116Protocol.encode(62)).map { it.cmd })
    }

    @Test
    fun splitsMemoPacketIntoOpusFrames() {
        val payload = ByteArray(6) + ByteArray(40) { 1 } + ByteArray(40) { 2 } + ByteArray(5)
        val frames = Sr116Protocol.opusFrames(payload)
        assertEquals(2, frames.size)
        assertTrue(frames[0].all { it == 1.toByte() })
        assertTrue(frames[1].all { it == 2.toByte() })
    }

    @Test
    fun stampsLocalWallClockSeconds() {
        val payload = Sr116Protocol.setTimePayload(epochSeconds = 1_000_000L, utcOffsetSeconds = 4 * 3600)
        assertContentEquals(hex("80 7A 0F 00 00 00 00"), payload)
    }
}
