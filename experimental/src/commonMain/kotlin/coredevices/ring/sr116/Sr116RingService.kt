package coredevices.ring.sr116

import co.touchlab.kermit.Logger
import com.juul.kable.Advertisement
import com.juul.kable.Peripheral
import com.juul.kable.Scanner
import com.juul.kable.State
import coredevices.ring.service.RecordingBackgroundScope
import coredevices.ring.service.recordings.RecordingProcessingQueue
import coredevices.ring.sr116.Sr116Protocol.AudioState
import coredevices.ring.sr116.Sr116Protocol.Cmd
import coredevices.ring.sr116.Sr116Protocol.u16
import coredevices.ring.storage.RecordingStorage
import coredevices.util.Platform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.uuid.Uuid
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt

sealed interface Sr116Status {
    data object NotSetUp : Sr116Status
    data object Searching : Sr116Status
    data class Connected(val battery: Int?, val recording: Boolean) : Sr116Status
    data class Downloading(val memo: Int, val memos: Int, val received: Int, val total: Int) : Sr116Status {
        val fraction: Float get() = if (total == 0) 0f else received.toFloat() / total
    }
}

/**
 * Keeps Jot connected to an SR116 ring. A memo recorded with four taps and ended with one tap
 * is pulled when the ring reports it saved (audio state 0x10 -> anything else), and memos left
 * on the ring while the phone was away are pulled on reconnect. Each memo is decoded to 16 kHz
 * PCM and handed to [RecordingProcessingQueue.queueLocalAudioProcessing].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Sr116RingService(
    private val prefs: Sr116Preferences,
    private val recordingStorage: RecordingStorage,
    private val recordingQueue: RecordingProcessingQueue,
    private val scope: RecordingBackgroundScope,
    private val platform: Platform,
) {
    private val logger = Logger.withTag("Sr116Ring")
    private val dispatcher = Dispatchers.Default.limitedParallelism(1)
    private var connectionJob: Job? = null
    private var connected = Sr116Status.Connected(battery = null, recording = false)

    private val _status = MutableStateFlow<Sr116Status>(Sr116Status.NotSetUp)
    val status: StateFlow<Sr116Status> = _status.asStateFlow()
    val savedRing: StateFlow<Sr116SavedRing?> = prefs.ring

    fun start() {
        configureSr116Central()
        val ring = prefs.ring.value ?: return
        connectionJob?.cancel()
        connectionJob = scope.launch(dispatcher) { stayConnected(ring) }
    }

    /** Finds a ring (one the OS already holds, or by scanning), remembers it and connects. */
    suspend fun setUp(timeout: Duration = 30.seconds): Boolean {
        configureSr116Central()
        val found = sr116ConnectedRings().firstOrNull()
            ?: withTimeoutOrNull(timeout) {
                Scanner {}.advertisements.first { it.isSr116() }
            }?.let { Sr116SavedRing(it.identifier.toString(), it.name ?: it.identifier.toString()) }
            ?: return false
        logger.i { "Set up ring ${found.name} (${found.identifier})" }
        prefs.save(found)
        start()
        return true
    }

    fun forget() {
        connectionJob?.cancel()
        connectionJob = null
        prefs.clear()
        _status.value = Sr116Status.NotSetUp
    }

    private fun Advertisement.isSr116(): Boolean {
        val n = name ?: peripheralName ?: ""
        return Sr116Protocol.NAME_PREFIXES.any { n.uppercase().startsWith(it) } ||
            manufacturerData(Sr116Protocol.MANUFACTURER_ID) != null
    }

    private suspend fun stayConnected(ring: Sr116SavedRing) {
        while (currentCoroutineContext().isActive) {
            _status.value = Sr116Status.Searching
            val peripheral = sr116Peripheral(ring.identifier, ring.name)
            if (peripheral == null) {
                logger.w { "Ring ${ring.identifier} unknown to the OS, retrying" }
                delay(RETRY_DELAY)
                continue
            }
            try {
                peripheral.connect()
                logger.i { "Connected to ${ring.name}" }
                session(peripheral)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.w(e) { "Ring link ended: ${e.message}" }
            } finally {
                withContext(NonCancellable) {
                    withTimeoutOrNull(5.seconds) { peripheral.disconnect() }
                }
            }
            delay(RETRY_DELAY)
        }
    }

    private suspend fun session(peripheral: Peripheral): Unit = coroutineScope {
        val link = Sr116Link(peripheral)
        val pulls = Channel<Unit>(Channel.CONFLATED)
        var battery: Int? = null
        var audioState = AudioState.IDLE

        fun publish() {
            connected = Sr116Status.Connected(battery, audioState == AudioState.RECORDING)
            if (_status.value !is Sr116Status.Downloading) _status.value = connected
        }

        launch(start = CoroutineStart.UNDISPATCHED) { link.receive() }
        launch {
            link.frames.collect { frame ->
                when (frame.cmd) {
                    Cmd.BATTERY -> frame.payload.firstOrNull()?.let { battery = it.toInt() and 0xFF }
                    Cmd.AUDIO_STATE -> frame.payload.firstOrNull()?.let {
                        val new = it.toInt() and 0xFF
                        if (audioState == AudioState.RECORDING && new != AudioState.RECORDING) pulls.trySend(Unit)
                        audioState = new
                    }
                }
                publish()
            }
        }

        val now = Clock.System.now()
        val offset = TimeZone.currentSystemDefault().offsetAt(now).totalSeconds
        link.request(Cmd.SET_TIME, Sr116Protocol.setTimePayload(now.epochSeconds, offset))
        link.request(Cmd.AUTO_HEART_RATE, Sr116Protocol.AUTO_HEART_RATE_OFF)
        link.request(Cmd.BATTERY, Sr116Protocol.QUERY)
        link.request(Cmd.AUDIO_STATE, Sr116Protocol.QUERY)
        publish()
        pulls.trySend(Unit)

        launch {
            while (true) {
                delay(HEARTBEAT_INTERVAL)
                link.send(Cmd.HEARTBEAT)
            }
        }
        launch {
            while (true) {
                delay(BATTERY_INTERVAL)
                link.request(Cmd.BATTERY, Sr116Protocol.QUERY)
            }
        }
        launch {
            for (unit in pulls) {
                platform.runWithBgTask("sr116_pull") {
                    withContext(dispatcher) {
                        delay(1.seconds)
                        pullAll(link)
                    }
                }
                publish()
            }
        }
        peripheral.state.first { it is State.Disconnected }
        throw IllegalStateException("ring disconnected")
    }

    private suspend fun pullAll(link: Sr116Link) {
        var pulled = 0
        while (true) {
            val state = link.request(Cmd.AUDIO_STATE, Sr116Protocol.QUERY)?.firstOrNull()?.toInt()?.and(0xFF)
            if (state == AudioState.RECORDING) return
            val count = link.request(Cmd.MEMO_COUNT)?.takeIf { it.size >= 2 }?.u16(0) ?: return
            if (count == 0) return
            logger.i { "$count memo(s) waiting on the ring" }
            val memo = try {
                download(link, memo = pulled + 1, memos = pulled + count)
            } finally {
                _status.value = connected
            }
            if (memo == null) {
                logger.w { "Ring didn't finish sending the memo; it can only be deleted after a finished send" }
                return
            }
            val fileId = memo.frames.takeIf { it.isNotEmpty() }?.let { frames ->
                val id = "ring_memo-${Uuid.random()}"
                val pcm = decodeSr116Opus(frames)
                recordingStorage.openRecordingSink(id, Sr116Protocol.SAMPLE_RATE, "audio/raw").use { it.write(pcm) }
                id
            }
            link.send(Cmd.MEMO_DELETE, Sr116Protocol.memoDeletePayload(memo.remaining))
            logger.i { "Memo saved as $fileId (${memo.frames.size * 20} ms), ${memo.remaining} left" }
            if (fileId != null) {
                recordingQueue.queueLocalAudioProcessing(fileId)
                scope.launch { platform.runWithBgTask("sr116_process") { awaitProcessing() } }
                link.send(Cmd.LIGHT, byteArrayOf(1))
            }
            pulled++
            if (memo.remaining == 0) return
        }
    }

    /** Keeps iOS from suspending Jot while a memo is transcribed and filed. */
    private suspend fun awaitProcessing() {
        withTimeoutOrNull(5.seconds) { recordingQueue.activeTaskIds.first { it.isNotEmpty() } }
        recordingQueue.activeTaskIds.first { it.isEmpty() }
    }

    private class Memo(val frames: List<ByteArray>, val remaining: Int)

    private suspend fun download(link: Sr116Link, memo: Int, memos: Int): Memo? = coroutineScope {
        val packets = HashMap<Int, ByteArray>()
        var total = 0
        var remaining: Int? = null
        var lastPacket = TimeSource.Monotonic.markNow()

        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            link.frames.collect { frame ->
                when (frame.cmd) {
                    Cmd.MEMO_PACKET -> {
                        packets[frame.index] = frame.payload
                        total = frame.total
                        lastPacket = TimeSource.Monotonic.markNow()
                        _status.value = Sr116Status.Downloading(memo, memos, packets.size, total)
                    }
                    Cmd.MEMO_DELETE -> if (frame.payload.size >= 2) remaining = frame.payload.u16(0)
                }
            }
        }
        _status.value = Sr116Status.Downloading(memo, memos, 0, 0)
        link.send(Cmd.STOP_TRANSFER)
        delay(1.seconds)
        link.writeGap = 150.milliseconds
        try {
            link.send(Cmd.MEMO_PACKET)
            val started = TimeSource.Monotonic.markNow()
            while (remaining == null) {
                delay(200.milliseconds)
                val idle = if (packets.isEmpty()) started.elapsedNow() else lastPacket.elapsedNow()
                if (idle > if (packets.isEmpty()) 8.seconds else 6.seconds) break
            }
        } finally {
            link.writeGap = 300.milliseconds
            collector.cancel()
        }
        val left = remaining ?: return@coroutineScope null
        if (packets.size < total) logger.w { "Memo arrived with ${total - packets.size} of $total packets missing" }
        Memo(packets.keys.sorted().flatMap { Sr116Protocol.opusFrames(packets.getValue(it)) }, left)
    }

    private companion object {
        val RETRY_DELAY = 5.seconds
        val HEARTBEAT_INTERVAL = 2.seconds
        val BATTERY_INTERVAL = 10.minutes
    }
}
