package coredevices.ring.sr116

import com.juul.kable.Peripheral

// Jot ships on iOS only; the SR116 path is not wired up on Android.
internal actual fun configureSr116Central() = Unit

internal actual suspend fun sr116Peripheral(identifier: String, name: String): Peripheral? = Peripheral(identifier)

internal actual suspend fun sr116ConnectedRings(): List<Sr116SavedRing> = emptyList()

internal actual fun decodeSr116Opus(frames: List<ByteArray>): ByteArray =
    throw UnsupportedOperationException("SR116 memos are only decoded on iOS")
