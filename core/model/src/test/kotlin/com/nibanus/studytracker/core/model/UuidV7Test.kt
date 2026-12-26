package com.nibanus.studytracker.core.model

import com.google.common.truth.Truth.assertThat
import java.util.Random
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assert.assertThrows
import org.junit.Test

class UuidV7Test {

    @Test
    fun generate_producesValidRfc9562FormatVersionAndVariant() {
        val id = UuidV7.generate()
        assertThat(UuidV7.isValidV7(id)).isTrue()

        val uuid = UUID.fromString(id)
        assertThat(uuid.version()).isEqualTo(7)
        assertThat(uuid.variant()).isEqualTo(2) // RFC 4122 / RFC 9562 IETF variant
    }

    @Test
    fun extractTimestampMs_matchesProvidedTimestamp() {
        val generator = UuidV7Generator(Random(42L))
        val ts = 1_798_285_795_123L
        val id = generator.next(ts)

        assertThat(UuidV7.isValidV7(id)).isTrue()
        assertThat(UuidV7.extractTimestampMs(id)).isEqualTo(ts)
    }

    @Test
    fun sameMillisecondBurst_isStrictlyMonotonicAndRollsOverTimestampSafely() {
        val generator = UuidV7Generator(Random(7L))
        val baseTs = 1_750_000_000_000L
        val ids = List(5_000) { generator.next(baseTs) }

        assertThat(ids.toSet()).hasSize(5_000)
        for (i in 1 until ids.size) {
            assertThat(ids[i]).isGreaterThan(ids[i - 1])
        }
        // Exceeding 12-bit sequence capacity (4096) smoothly increments logical timestamp.
        assertThat(UuidV7.extractTimestampMs(ids.last())).isAtLeast(baseTs + 1L)
    }

    @Test
    fun backwardClockDrift_preservesStrictLexicographicMonotonicity() {
        val generator = UuidV7Generator(Random(99L))
        val first = generator.next(2_000_000_000_000L)
        val drifted = generator.next(1_999_999_995_000L)

        assertThat(drifted).isGreaterThan(first)
        assertThat(UuidV7.extractTimestampMs(drifted)).isAtLeast(2_000_000_000_000L)
    }

    @Test
    fun concurrentGeneration_isThreadSafeAndUnique() {
        val generator = UuidV7Generator()
        val threads = 8
        val perThread = 500
        val pool = Executors.newFixedThreadPool(threads)
        try {
            val futures = (0 until threads).map {
                pool.submit(
                    Callable {
                        List(perThread) { generator.next() }
                    },
                )
            }
            val all = futures.flatMap { it.get() }
            assertThat(all).hasSize(threads * perThread)
            assertThat(all.toSet()).hasSize(threads * perThread)
            all.forEach { assertThat(UuidV7.isValidV7(it)).isTrue() }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun negativeTimestamp_throwsIllegalArgument() {
        val generator = UuidV7Generator(Random(1L))
        assertThrows(IllegalArgumentException::class.java) {
            generator.next(-1L)
        }
    }
}
