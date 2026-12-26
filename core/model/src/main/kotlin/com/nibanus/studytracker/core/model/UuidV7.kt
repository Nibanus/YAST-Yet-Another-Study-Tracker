package com.nibanus.studytracker.core.model

import java.security.SecureRandom
import java.util.Random
import java.util.UUID

/**
 * RFC 9562 Section 5.7 / 6.2 (Method 1) monotonic time-ordered UUIDv7 generator.
 *
 * Bit layout (128 bits):
 * - Bits 0..47   (48 bits): Unix epoch timestamp in milliseconds (big-endian unsigned).
 * - Bits 48..51  (4 bits) : Version = 0b0111 (7).
 * - Bits 52..63  (12 bits): Monotonic sub-millisecond sequence counter (`rand_a`).
 * - Bits 64..65  (2 bits) : Variant = 0b10 (RFC 9562).
 * - Bits 66..127 (62 bits): Cryptographically random bits (`rand_b`).
 *
 * Thread-safe and strictly lexicographically monotonic across concurrent bursts and minor
 * backward wall-clock drift.
 */
class UuidV7Generator(
    private val random: Random = SecureRandom(),
) {
    private val lock = Any()
    private var lastTimestampMs: Long = -1L
    private var sequence: Int = 0

    /**
     * Generates a canonical 36-character lowercase UUIDv7 string for [timestampMs].
     */
    fun next(timestampMs: Long = System.currentTimeMillis()): String =
        nextUuid(timestampMs).toString()

    /**
     * Generates a [UUID] instance conforming to RFC 9562 UUIDv7 for [timestampMs].
     */
    fun nextUuid(timestampMs: Long = System.currentTimeMillis()): UUID {
        require(timestampMs in 0L..MAX_TIMESTAMP_MS) {
            "timestampMs must fit in unsigned 48 bits (0..$MAX_TIMESTAMP_MS), got $timestampMs"
        }

        val effectiveTs: Long
        val effectiveSeq: Int
        synchronized(lock) {
            if (timestampMs > lastTimestampMs) {
                lastTimestampMs = timestampMs
                // Seed top bit 0 (0..2047) so >=2048 same-ms generations fit before clock advance.
                sequence = random.nextInt(INITIAL_SEQUENCE_BOUND)
            } else {
                sequence += 1
                if (sequence > MAX_SEQUENCE) {
                    lastTimestampMs += 1L
                    sequence = random.nextInt(INITIAL_SEQUENCE_BOUND)
                }
            }
            effectiveTs = lastTimestampMs
            effectiveSeq = sequence
        }

        val msb = ((effectiveTs and TIMESTAMP_MASK) shl 16) or
            VERSION_7_BITS or
            (effectiveSeq.toLong() and SEQUENCE_MASK)
        val lsb = (random.nextLong() and VARIANT_PAYLOAD_MASK) or VARIANT_RFC9562_BITS
        return UUID(msb, lsb)
    }

    private companion object {
        const val MAX_TIMESTAMP_MS: Long = 0xFFFF_FFFF_FFFFL
        const val TIMESTAMP_MASK: Long = 0xFFFF_FFFF_FFFFL
        const val VERSION_7_BITS: Long = 0x0000_0000_0000_7000L
        const val SEQUENCE_MASK: Long = 0x0FFFL
        const val MAX_SEQUENCE: Int = 0x0FFF
        const val INITIAL_SEQUENCE_BOUND: Int = 0x0800
        const val VARIANT_PAYLOAD_MASK: Long = 0x3FFF_FFFF_FFFF_FFFFL
        const val VARIANT_RFC9562_BITS: Long = Long.MIN_VALUE // 0b10 << 62
    }
}

/**
 * Default process-wide RFC 9562 monotonic UUIDv7 generator and parser utilities.
 */
object UuidV7 {
    private val defaultGenerator = UuidV7Generator()
    private val canonicalRegex = Regex(
        "^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$",
    )

    /** Generates a new monotonic lowercase UUIDv7 string using the system wall clock. */
    fun generate(): String = defaultGenerator.next()

    /** Generates a new monotonic [UUID] using the system wall clock. */
    fun generateUuid(): UUID = defaultGenerator.nextUuid()

    /** Extracts the 48-bit Unix epoch millisecond timestamp embedded in a UUIDv7 string. */
    fun extractTimestampMs(uuidString: String): Long {
        val uuid = UUID.fromString(uuidString)
        require(uuid.version() == 7) { "Not a UUIDv7: $uuidString" }
        return uuid.mostSignificantBits ushr 16
    }

    /** Returns true if [uuidString] is a canonical lowercase RFC 9562 UUIDv7. */
    fun isValidV7(uuidString: String): Boolean = canonicalRegex.matches(uuidString)
}
