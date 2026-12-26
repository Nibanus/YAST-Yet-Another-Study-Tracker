package com.nibanus.studytracker.core.model

/**
 * Allocation-light duration formatting utilities for live 1Hz chronometers,
 * compact subject chips, and analytics labels.
 *
 * All functions clamp negative inputs to `0ms` unless explicitly signed (e.g. [formatSignedDelta]).
 */
object DurationFormatter {

    /**
     * Formats [durationMs] as zero-padded `HH:MM:SS` (e.g., `00:00:00`, `01:23:45`, `100:05:09`).
     */
    fun formatHhMmSs(durationMs: Long): String {
        val totalSeconds = durationMs.coerceAtLeast(0L) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L

        return buildString(10) {
            appendTwoOrMoreDigits(hours)
            append(':')
            appendTwoDigits(minutes.toInt())
            append(':')
            appendTwoDigits(seconds.toInt())
        }
    }

    /**
     * Formats [durationMs] as `MM:SS` where minutes are cumulative (e.g., `00:00`, `25:00`, `90:05`).
     * Ideal for Pomodoro and Countdown readouts.
     */
    fun formatMmSs(durationMs: Long): String {
        val totalSeconds = durationMs.coerceAtLeast(0L) / 1_000L
        val totalMinutes = totalSeconds / 60L
        val seconds = (totalSeconds % 60L).toInt()

        return buildString(8) {
            appendTwoOrMoreDigits(totalMinutes)
            append(':')
            appendTwoDigits(seconds)
        }
    }

    /**
     * Formats [durationMs] adaptively: `MM:SS` below 1 hour, `HH:MM:SS` at or above 1 hour.
     */
    fun formatAdaptive(durationMs: Long): String {
        val clamped = durationMs.coerceAtLeast(0L)
        return if (clamped >= 3_600_000L) formatHhMmSs(clamped) else formatMmSs(clamped)
    }

    /**
     * Formats [durationMs] as `HH:MM` (truncating seconds), useful for OLED Dim Mode
     * when seconds are hidden.
     */
    fun formatHhMm(durationMs: Long): String {
        val totalMinutes = durationMs.coerceAtLeast(0L) / 60_000L
        val hours = totalMinutes / 60L
        val minutes = (totalMinutes % 60L).toInt()

        return buildString(7) {
            appendTwoOrMoreDigits(hours)
            append(':')
            appendTwoDigits(minutes)
        }
    }

    /**
     * Formats only the two-digit seconds component (`00`..`59`) of [durationMs],
     * useful for styling dimmed `:SS` suffixes in Swiss Minimalist timer faces.
     */
    fun formatSecondsPadded(durationMs: Long): String {
        val seconds = ((durationMs.coerceAtLeast(0L) / 1_000L) % 60L).toInt()
        return buildString(2) { appendTwoDigits(seconds) }
    }

    /**
     * Formats [durationMs] in human-compact form:
     * - `0ms` -> `"0m"`
     * - `1s..59s` -> `"45s"` (when [showSecondsUnderMinute] is true) or `"<1m"` (when false)
     * - `1m..59m` -> `"42m"`
     * - `>= 1h` -> `"1h 25m"` (or `"2h"` when remainder minutes are 0 and [showZeroMinutes] is false)
     */
    fun formatCompact(
        durationMs: Long,
        showSecondsUnderMinute: Boolean = true,
        showZeroMinutes: Boolean = false,
    ): String {
        val totalSeconds = durationMs.coerceAtLeast(0L) / 1_000L
        if (totalSeconds == 0L) return "0m"
        if (totalSeconds < 60L) {
            return if (showSecondsUnderMinute) "${totalSeconds}s" else "<1m"
        }

        val totalMinutes = totalSeconds / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L

        return when {
            hours == 0L -> "${minutes}m"
            minutes == 0L && !showZeroMinutes -> "${hours}h"
            else -> "${hours}h ${minutes}m"
        }
    }

    /**
     * Formats a signed millisecond delta cleanly (e.g., `"+1h 12m"`, `"-24m"`, `"0m"`).
     */
    fun formatSignedDelta(deltaMs: Long): String {
        if (deltaMs == 0L) return "0m"
        val sign = if (deltaMs > 0L) "+" else "-"
        val absMs = if (deltaMs == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(deltaMs)
        val formatted = formatCompact(absMs)
        return if (formatted == "0m") "0m" else "$sign$formatted"
    }

    private fun StringBuilder.appendTwoOrMoreDigits(value: Long) {
        if (value < 10L) {
            append('0')
        }
        append(value)
    }

    private fun StringBuilder.appendTwoDigits(value: Int) {
        append(('0'.code + (value / 10)).toChar())
        append(('0'.code + (value % 10)).toChar())
    }
}
