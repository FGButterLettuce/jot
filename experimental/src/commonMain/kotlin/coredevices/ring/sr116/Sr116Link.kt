package coredevices.ring.sr116

import com.juul.kable.DiscoveredCharacteristic
import com.juul.kable.Peripheral
import com.juul.kable.WriteType
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/** Framed request/notify I/O over one connected ring. */
internal class Sr116Link(private val peripheral: Peripheral) {
    private val decoder = Sr116FrameDecoder()
    private val _frames = MutableSharedFlow<Sr116Frame>(extraBufferCapacity = 1024)
    val frames: SharedFlow<Sr116Frame> = _frames.asSharedFlow()

    private val writeLock = Mutex()
    private var lastWrite: TimeMark? = null

    /** The ring drops writes that arrive too close together. */
    var writeGap: Duration = 300.milliseconds

    private fun characteristic(uuid: Uuid): DiscoveredCharacteristic =
        peripheral.services.value
            ?.firstOrNull { it.serviceUuid == Sr116Protocol.SERVICE }
            ?.characteristics
            ?.firstOrNull { it.characteristicUuid == uuid }
            ?: error("ring characteristic $uuid not found")

    /** Suspends while the link is up, publishing every frame the ring sends. */
    suspend fun receive() {
        decoder.reset()
        peripheral.observe(characteristic(Sr116Protocol.NOTIFY)).collect { chunk ->
            decoder.feed(chunk).forEach { _frames.emit(it) }
        }
    }

    suspend fun send(cmd: Int, payload: ByteArray = ByteArray(0)) {
        val data = Sr116Protocol.encode(cmd, payload)
        writeLock.withLock {
            val wait = lastWrite?.let { writeGap - it.elapsedNow() } ?: Duration.ZERO
            if (wait > Duration.ZERO) delay(wait)
            peripheral.write(characteristic(Sr116Protocol.WRITE), data, WriteType.WithoutResponse)
            lastWrite = TimeSource.Monotonic.markNow()
        }
    }

    suspend fun request(
        cmd: Int,
        payload: ByteArray = ByteArray(0),
        reply: Int = cmd,
        timeout: Duration = 3.seconds,
    ): ByteArray? = coroutineScope {
        val answer = async(start = CoroutineStart.UNDISPATCHED) { frames.first { it.cmd == reply } }
        send(cmd, payload)
        val frame = withTimeoutOrNull(timeout) { answer.await() }
        answer.cancel()
        frame?.payload
    }
}
