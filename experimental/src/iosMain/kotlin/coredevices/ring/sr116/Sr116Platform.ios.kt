package coredevices.ring.sr116

import co.touchlab.kermit.Logger
import com.juul.kable.CentralManager
import com.juul.kable.Peripheral
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioPCMFormatInt16
import platform.AVFAudio.AVAudioCompressedBuffer
import platform.AVFAudio.AVAudioConverter
import platform.AVFAudio.AVAudioConverterInputStatus_HaveData
import platform.AVFAudio.AVAudioConverterInputStatus_NoDataNow
import platform.AVFAudio.AVAudioConverterOutputStatus_Error
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioPCMBuffer
import platform.CoreAudioTypes.AudioStreamBasicDescription
import platform.CoreAudioTypes.kAudioFormatOpus
import platform.CoreBluetooth.CBCentralManager
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBUUID
import platform.posix.memcpy
import kotlin.uuid.Uuid

private val logger = Logger.withTag("Sr116Platform")

internal actual fun configureSr116Central() {
    try {
        CentralManager.configure { stateRestoration = true }
    } catch (e: IllegalStateException) {
        // Already configured (or already created) for this launch.
    }
}

internal actual fun sr116Peripheral(identifier: String, name: String): Peripheral? {
    val uuid = runCatching { Uuid.parse(identifier) }.getOrNull() ?: return null
    fromUuid(uuid)?.let { return it }
    // Peripherals the system already holds only resolve after asking for connected peripherals.
    sr116ConnectedRings()
    return fromUuid(uuid)
}

private fun fromUuid(uuid: Uuid): Peripheral? = try {
    Peripheral(uuid) { forceCharacteristicEqualityByUuid = true }
} catch (e: NoSuchElementException) {
    null
}

internal actual fun sr116ConnectedRings(): List<Sr116SavedRing> {
    @Suppress("UNCHECKED_CAST")
    val held = CBCentralManager().retrieveConnectedPeripheralsWithServices(
        listOf(CBUUID.UUIDWithString(Sr116Protocol.SERVICE.toString()))
    ) as List<CBPeripheral>
    return held.map { Sr116SavedRing(it.identifier.UUIDString.lowercase(), it.name ?: "Ring") }
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun decodeSr116Opus(frames: List<ByteArray>): ByteArray {
    if (frames.isEmpty()) return ByteArray(0)
    val inFormat = memScoped {
        val asbd = alloc<AudioStreamBasicDescription>().apply {
            mSampleRate = Sr116Protocol.SAMPLE_RATE.toDouble()
            mFormatID = kAudioFormatOpus
            mFormatFlags = 0u
            mBytesPerPacket = 0u
            mFramesPerPacket = Sr116Protocol.OPUS_FRAME_SAMPLES.toUInt()
            mBytesPerFrame = 0u
            mChannelsPerFrame = 1u
            mBitsPerChannel = 0u
        }
        AVAudioFormat(streamDescription = asbd.ptr)
    }
    val outFormat = AVAudioFormat(
        commonFormat = AVAudioPCMFormatInt16,
        sampleRate = Sr116Protocol.SAMPLE_RATE.toDouble(),
        channels = 1u,
        interleaved = true,
    )
    val converter = requireNotNull(AVAudioConverter(fromFormat = inFormat, toFormat = outFormat)) {
        "Opus decoding unavailable"
    }
    val out = ByteArray(frames.size * Sr116Protocol.OPUS_FRAME_SAMPLES * 2)
    var written = 0
    for (batch in frames.chunked(BATCH)) {
        val compressed = AVAudioCompressedBuffer(
            format = inFormat,
            packetCapacity = batch.size.toUInt(),
            maximumPacketSize = Sr116Protocol.OPUS_FRAME_SIZE.toLong(),
        )
        val descriptions = requireNotNull(compressed.packetDescriptions)
        val data = requireNotNull(compressed.data).reinterpret<ByteVar>()
        var offset = 0
        batch.forEachIndexed { i, packet ->
            packet.usePinned { pinned ->
                memcpy(data + offset, pinned.addressOf(0), packet.size.toULong())
            }
            descriptions[i].mStartOffset = offset.toLong()
            descriptions[i].mVariableFramesInPacket = 0u
            descriptions[i].mDataByteSize = packet.size.toUInt()
            offset += packet.size
        }
        compressed.packetCount = batch.size.toUInt()
        compressed.byteLength = offset.toUInt()

        val pcm = requireNotNull(
            AVAudioPCMBuffer(pCMFormat = outFormat, frameCapacity = (batch.size * Sr116Protocol.OPUS_FRAME_SAMPLES).toUInt())
        )
        var supplied = false
        val status = converter.convertToBuffer(pcm, error = null) { _, inputStatus ->
            if (supplied) {
                inputStatus?.set(0, AVAudioConverterInputStatus_NoDataNow)
                null
            } else {
                supplied = true
                inputStatus?.set(0, AVAudioConverterInputStatus_HaveData)
                compressed
            }
        }
        if (status == AVAudioConverterOutputStatus_Error) {
            logger.e { "Opus decode failed" }
            break
        }
        val samples = requireNotNull(pcm.int16ChannelData)[0]
        val bytes = requireNotNull(samples).readBytes(pcm.frameLength.toInt() * 2)
        bytes.copyInto(out, written)
        written += bytes.size
    }
    return out.copyOf(written)
}

private const val BATCH = 50
