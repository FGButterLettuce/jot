package coredevices.ring.sr116

import com.juul.kable.Peripheral

/** Opts the shared Kable central into CoreBluetooth state restoration (iOS); no-op elsewhere. */
internal expect fun configureSr116Central()

/** A peripheral for a ring seen before, including one the OS already holds a link to. */
internal expect suspend fun sr116Peripheral(identifier: String, name: String): Peripheral?

/** Rings the OS already has a link to; they don't advertise, so a scan can't find them. */
internal expect suspend fun sr116ConnectedRings(): List<Sr116SavedRing>

/** Decodes the ring's 16 kHz mono Opus frames to 16-bit little-endian PCM. */
internal expect fun decodeSr116Opus(frames: List<ByteArray>): ByteArray
