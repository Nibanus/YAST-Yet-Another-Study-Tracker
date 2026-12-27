package com.nibanus.studytracker.core.model.calendar

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.charset.StandardCharsets
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Zero-dependency RFC 5545 `.ics` and Google Calendar `.zip` parser with safe HTTPS-only URL
 * validation and bounded recurrence expansion.
 */
object IcsCalendarParser {

    const val MAX_ICAL_BYTES: Int = 15 * 1024 * 1024
    const val MAX_EXPANDED_OCCURRENCES_PER_EVENT: Int = 400
    const val MAX_TOTAL_EVENTS: Int = 2_000

    private const val MAX_ZIP_ENTRIES: Int = 256
    private const val MAX_RECURRENCE_SCAN_PERIODS: Int = 20_000
    private const val UNTITLED_EVENT: String = "(Untitled event)"

    private val WEBCAL_PREFIX_REGEX = Regex("^webcal://", RegexOption.IGNORE_CASE)
    private val HTTPS_PREFIX_REGEX = Regex("^https://", RegexOption.IGNORE_CASE)
    private val DURATION_REGEX = Regex(
        "^([+-])?P(?:(\\d+)W|(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?)$",
        RegexOption.IGNORE_CASE,
    )
    private val BYDAY_TOKEN_REGEX = Regex("^([+-]?\\d+)?(MO|TU|WE|TH|FR|SA|SU)$", RegexOption.IGNORE_CASE)

    /**
     * Common Windows timezone names emitted by Outlook / Exchange / Office 365 `.ics` feeds,
     * mapped to canonical IANA [ZoneId] identifiers.
     */
    private val WINDOWS_TO_IANA_ZONES: Map<String, String> = mapOf(
        "se asia standard time" to "Asia/Bangkok",
        "pacific standard time" to "America/Los_Angeles",
        "pacific standard time (mexico)" to "America/Tijuana",
        "mountain standard time" to "America/Denver",
        "us mountain standard time" to "America/Phoenix",
        "central standard time" to "America/Chicago",
        "central standard time (mexico)" to "America/Mexico_City",
        "eastern standard time" to "America/New_York",
        "us eastern standard time" to "America/Indianapolis",
        "atlantic standard time" to "America/Halifax",
        "newfoundland standard time" to "America/St_Johns",
        "alaskan standard time" to "America/Anchorage",
        "hawaiian standard time" to "Pacific/Honolulu",
        "gmt standard time" to "Europe/London",
        "greenwich standard time" to "Atlantic/Reykjavik",
        "w. europe standard time" to "Europe/Berlin",
        "central europe standard time" to "Europe/Budapest",
        "central european standard time" to "Europe/Warsaw",
        "romance standard time" to "Europe/Paris",
        "e. europe standard time" to "Europe/Chisinau",
        "fle standard time" to "Europe/Kiev",
        "gtb standard time" to "Europe/Bucharest",
        "russian standard time" to "Europe/Moscow",
        "turkey standard time" to "Europe/Istanbul",
        "tokyo standard time" to "Asia/Tokyo",
        "korea standard time" to "Asia/Seoul",
        "china standard time" to "Asia/Shanghai",
        "taipei standard time" to "Asia/Taipei",
        "singapore standard time" to "Asia/Singapore",
        "india standard time" to "Asia/Kolkata",
        "arabian standard time" to "Asia/Dubai",
        "israel standard time" to "Asia/Jerusalem",
        "aus eastern standard time" to "Australia/Sydney",
        "cen. australia standard time" to "Australia/Adelaide",
        "e. australia standard time" to "Australia/Brisbane",
        "w. australia standard time" to "Australia/Perth",
        "new zealand standard time" to "Pacific/Auckland",
        "e. south america standard time" to "America/Sao_Paulo",
        "sa pacific standard time" to "America/Bogota",
        "south africa standard time" to "Africa/Johannesburg",
        "utc" to "UTC",
        "etc/utc" to "UTC",
        "coordinated universal time" to "UTC",
        "gmt" to "UTC",
        "us/eastern" to "America/New_York",
        "us/central" to "America/Chicago",
        "us/mountain" to "America/Denver",
        "us/pacific" to "America/Los_Angeles",
    )

    /**
     * Validates and normalizes a user-provided iCal feed URL.
     *
     * - Converts leading `webcal://` (case-insensitive) to `https://`.
     * - Strictly requires the `https` scheme (rejects `http://`, `file://`, etc.).
     * - Rejects embedded userInfo credentials, blank hosts, localhost, `.local`, private/loopback/
     *   link-local IPv4 ranges, and IPv6 loopback/link-local/ULA/IPv4-mapped private addresses.
     */
    fun validateAndNormalizeIcalUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Calendar URL cannot be empty."))
        }
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) {
            return Result.failure(IllegalArgumentException("Calendar URL must not contain whitespace or control characters."))
        }

        val normalized = when {
            WEBCAL_PREFIX_REGEX.containsMatchIn(trimmed) ->
                WEBCAL_PREFIX_REGEX.replaceFirst(trimmed, "https://")
            HTTPS_PREFIX_REGEX.containsMatchIn(trimmed) ->
                HTTPS_PREFIX_REGEX.replaceFirst(trimmed, "https://")
            else -> trimmed
        }

        val uri = try {
            URI(normalized)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Invalid calendar URL syntax.", e))
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https") {
            val message = if (scheme == "http") {
                "Only secure https:// (or webcal://) calendar URLs are allowed; plain http:// is blocked."
            } else {
                "Only https:// or webcal:// calendar URLs are supported (found '${scheme ?: "none"}')."
            }
            return Result.failure(IllegalArgumentException(message))
        }

        if (!uri.rawUserInfo.isNullOrEmpty() || !uri.userInfo.isNullOrEmpty() || uri.rawAuthority?.contains('@') == true) {
            return Result.failure(IllegalArgumentException("Calendar URL must not contain embedded credentials."))
        }

        val rawHost = uri.host
        if (rawHost.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Calendar URL must include a valid host name."))
        }

        if (isForbiddenHost(rawHost)) {
            return Result.failure(IllegalArgumentException("Private, local, or loopback hosts are not allowed: $rawHost"))
        }

        if (uri.port != -1 && uri.port !in 1..65535) {
            return Result.failure(IllegalArgumentException("Calendar URL has an invalid port."))
        }

        return Result.success(normalized)
    }

    /**
     * Extracts one or more `(entryName, utf8IcsText)` documents from raw `.ics` or Google Calendar
     * `.zip` export bytes, strictly enforcing [MAX_ICAL_BYTES] and rejecting ZIP path traversal.
     */
    fun extractIcsDocumentsFromBytes(
        bytes: ByteArray,
        fileNameHint: String? = null,
    ): Result<List<Pair<String, String>>> {
        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Calendar file is empty."))
        }
        if (bytes.size > MAX_ICAL_BYTES) {
            return Result.failure(
                IllegalArgumentException(
                    "Calendar file exceeds the ${MAX_ICAL_BYTES / (1024 * 1024)} MB safety limit.",
                ),
            )
        }

        val isZipLocalHeader = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()

        val isZipEmptyArchive = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x05.toByte() &&
            bytes[3] == 0x06.toByte()

        if (isZipEmptyArchive) {
            return Result.failure(IllegalArgumentException("ZIP archive does not contain any .ics calendar files."))
        }

        if (isZipLocalHeader) {
            return extractFromZipBytes(bytes)
        }

        val text = String(bytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")
        if (!text.contains("BEGIN:VCALENDAR", ignoreCase = true) &&
            !text.contains("BEGIN:VEVENT", ignoreCase = true)
        ) {
            return Result.failure(
                IllegalArgumentException("File does not look like a valid iCalendar (.ics) document."),
            )
        }

        val displayName = fileNameHint?.trim()?.takeIf { it.isNotEmpty() } ?: "calendar.ics"
        return Result.success(listOf(displayName to text))
    }

    /**
     * Parses an RFC 5545 `.ics` document and expands bounded occurrences intersecting
     * `[windowStartUtcMs, windowEndUtcMs]`, sorted by `startUtcMs` ascending and capped at
     * [MAX_TOTAL_EVENTS].
     */
    fun parseIcs(
        icsText: String,
        windowStartUtcMs: Long,
        windowEndUtcMs: Long,
        fallbackZoneId: ZoneId,
        fallbackCalendarName: String? = null,
    ): List<ParsedCalendarEvent> {
        if (icsText.isBlank() || windowEndUtcMs < windowStartUtcMs) return emptyList()

        val unfoldedLines = unfoldLines(icsText)
        val componentStack = ArrayDeque<String>()

        var calendarName: String? = null
        var currentEvent: MutableRawEvent? = null
        val rawEvents = ArrayList<RawVEvent>()

        for (rawLine in unfoldedLines) {
            if (rawLine.isBlank()) continue
            val parsed = parseContentLine(rawLine) ?: continue
            val name = parsed.name

            if (name == "BEGIN") {
                val component = parsed.value.trim().uppercase(Locale.ROOT)
                componentStack.addLast(component)
                if (component == "VEVENT" && currentEvent == null) {
                    currentEvent = MutableRawEvent()
                }
                continue
            }

            if (name == "END") {
                val component = parsed.value.trim().uppercase(Locale.ROOT)
                if (component == "VEVENT" && componentStack.lastOrNull() == "VEVENT" && currentEvent != null) {
                    rawEvents.add(currentEvent.toImmutable())
                    currentEvent = null
                }
                if (componentStack.isNotEmpty()) {
                    if (componentStack.last() == component) {
                        componentStack.removeLast()
                    } else {
                        val idx = componentStack.lastIndexOf(component)
                        if (idx >= 0) {
                            while (componentStack.size > idx) {
                                if (componentStack.removeLast() == "VEVENT" && currentEvent != null) {
                                    rawEvents.add(currentEvent.toImmutable())
                                    currentEvent = null
                                }
                            }
                        }
                    }
                }
                continue
            }

            val topComponent = componentStack.lastOrNull()
            if (topComponent == "VCALENDAR" || topComponent == null) {
                if (name == "X-WR-CALNAME") {
                    val candidateName = unescapeText(parsed.value).trim()
                    if (candidateName.isNotEmpty()) {
                        calendarName = candidateName
                    }
                }
                continue
            }

            // Strictly ignore properties inside VALARM, VTIMEZONE, STANDARD, DAYLIGHT, etc.
            if (topComponent != "VEVENT") continue
            val event = currentEvent ?: continue

            when (name) {
                "UID" -> event.uid = parsed.value.trim()
                "SUMMARY" -> event.summary = unescapeText(parsed.value)
                "DESCRIPTION" -> event.description = unescapeText(parsed.value)
                "LOCATION" -> event.location = unescapeText(parsed.value)
                "STATUS" -> event.status = parsed.value.trim().uppercase(Locale.ROOT)
                "DTSTART" -> event.dtStart = parsed
                "DTEND" -> event.dtEnd = parsed
                "DURATION" -> event.durationRaw = parsed.value.trim()
                "RRULE" -> event.rruleRaw = parsed.value.trim()
                "EXDATE" -> event.exdates.add(parsed)
                "RECURRENCE-ID" -> event.recurrenceId = parsed
            }
        }

        val resolvedCalendarName = calendarName ?: fallbackCalendarName?.trim()?.takeIf { it.isNotEmpty() }

        // Collect all RECURRENCE-ID overrides (including STATUS:CANCELLED overrides!) grouped by UID
        // so master RRULE expansion always skips overridden or cancelled instances.
        val overrideUtcByUid = HashMap<String, MutableSet<Long>>()
        val overrideDatesByUid = HashMap<String, MutableSet<LocalDate>>()
        for (raw in rawEvents) {
            val recLine = raw.recurrenceId ?: continue
            val uid = raw.uid?.takeIf { it.isNotEmpty() } ?: continue
            val recDt = parseDateTime(recLine.value, recLine.params, fallbackZoneId) ?: continue
            overrideUtcByUid.getOrPut(uid) { HashSet() }.add(recDt.utcMs)
            overrideDatesByUid.getOrPut(uid) { HashSet() }.add(recDt.localDate)
        }

        val results = ArrayList<ParsedCalendarEvent>()

        for (raw in rawEvents) {
            if (raw.status == "CANCELLED") continue
            val dtStartLine = raw.dtStart ?: continue
            val startDt = parseDateTime(dtStartLine.value, dtStartLine.params, fallbackZoneId) ?: continue

            val title = raw.summary?.trim()?.takeIf { it.isNotEmpty() } ?: UNTITLED_EVENT
            val description = raw.description?.trim()?.takeIf { it.isNotEmpty() }
            val location = raw.location?.trim()?.takeIf { it.isNotEmpty() }
            val baseUid = raw.uid?.takeIf { it.isNotEmpty() }
                ?: "ics-${startDt.utcMs}-${title.hashCode().toUInt().toString(16)}"

            val endUtcMs = computeEndUtcMs(
                startDt = startDt,
                dtEndLine = raw.dtEnd,
                durationRaw = raw.durationRaw,
                fallbackZoneId = fallbackZoneId,
            )

            val rruleRaw = raw.rruleRaw
            if (rruleRaw.isNullOrBlank() || raw.recurrenceId != null) {
                if (intersectsWindow(startDt.utcMs, endUtcMs, windowStartUtcMs, windowEndUtcMs)) {
                    results.add(
                        ParsedCalendarEvent(
                            uid = baseUid,
                            title = title,
                            description = description,
                            location = location,
                            calendarName = resolvedCalendarName,
                            startUtcMs = startDt.utcMs,
                            endUtcMs = endUtcMs,
                            isAllDay = startDt.isDateOnly,
                        ),
                    )
                }
            } else {
                val excludedUtcMs = HashSet<Long>()
                val excludedDates = HashSet<LocalDate>()
                overrideUtcByUid[baseUid]?.let { excludedUtcMs.addAll(it) }
                overrideDatesByUid[baseUid]?.let { excludedDates.addAll(it) }

                for (exLine in raw.exdates) {
                    for (token in exLine.value.split(',')) {
                        val parsedEx = parseDateTime(token.trim(), exLine.params, fallbackZoneId) ?: continue
                        excludedUtcMs.add(parsedEx.utcMs)
                        if (parsedEx.isDateOnly || startDt.isDateOnly) {
                            excludedDates.add(parsedEx.localDate)
                        }
                    }
                }

                val expanded = expandRRule(
                    baseUid = baseUid,
                    title = title,
                    description = description,
                    location = location,
                    calendarName = resolvedCalendarName,
                    startDt = startDt,
                    endUtcMs = endUtcMs,
                    rruleRaw = rruleRaw,
                    excludedUtcMs = excludedUtcMs,
                    excludedDates = excludedDates,
                    windowStartUtcMs = windowStartUtcMs,
                    windowEndUtcMs = windowEndUtcMs,
                    fallbackZoneId = fallbackZoneId,
                )
                results.addAll(expanded)
            }
        }

        results.sortWith(
            compareBy<ParsedCalendarEvent> { it.startUtcMs }
                .thenBy { it.endUtcMs }
                .thenBy { it.title }
                .thenBy { it.uid },
        )

        return if (results.size > MAX_TOTAL_EVENTS) {
            results.subList(0, MAX_TOTAL_EVENTS).toList()
        } else {
            results
        }
    }

    // -------------------------------------------------------------------------
    // ZIP Extraction
    // -------------------------------------------------------------------------

    private fun extractFromZipBytes(bytes: ByteArray): Result<List<Pair<String, String>>> {
        val docs = ArrayList<Pair<String, String>>()
        var cumulativeBytes = 0L
        var entryCount = 0
        val buffer = ByteArray(8_192)

        return try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryCount += 1
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        return Result.failure(
                            IllegalArgumentException("ZIP archive contains too many entries (limit $MAX_ZIP_ENTRIES)."),
                        )
                    }

                    val name = entry.name
                    if (isUnsafeZipEntryName(name)) {
                        return Result.failure(
                            IllegalArgumentException("Unsafe path traversal entry in ZIP archive: $name"),
                        )
                    }

                    if (!entry.isDirectory && isEligibleIcsZipEntry(name)) {
                        if (entry.size > MAX_ICAL_BYTES) {
                            return Result.failure(
                                IllegalArgumentException(
                                    "Uncompressed calendar archive exceeds the ${MAX_ICAL_BYTES / (1024 * 1024)} MB safety limit.",
                                ),
                            )
                        }

                        val out = ByteArrayOutputStream()
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            cumulativeBytes += read
                            if (cumulativeBytes > MAX_ICAL_BYTES) {
                                return Result.failure(
                                    IllegalArgumentException(
                                        "Uncompressed calendar archive exceeds the ${MAX_ICAL_BYTES / (1024 * 1024)} MB safety limit.",
                                    ),
                                )
                            }
                            out.write(buffer, 0, read)
                        }

                        val text = String(out.toByteArray(), StandardCharsets.UTF_8).removePrefix("\uFEFF")
                        if (text.contains("BEGIN:VCALENDAR", ignoreCase = true) ||
                            text.contains("BEGIN:VEVENT", ignoreCase = true)
                        ) {
                            docs.add(name to text)
                        }
                    }

                    zis.closeEntry()
                }
            }

            if (docs.isEmpty()) {
                Result.failure(IllegalArgumentException("ZIP archive does not contain any .ics calendar files."))
            } else {
                Result.success(docs)
            }
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Failed to read calendar ZIP archive: ${e.message}", e))
        }
    }

    private fun isUnsafeZipEntryName(name: String): Boolean {
        if (name.isEmpty() || name.contains('\u0000')) return true
        if (name.startsWith("/") || name.startsWith("\\")) return true
        if (name.contains(':')) return true
        val segments = name.split('/', '\\')
        return segments.any { it == ".." }
    }

    private fun isEligibleIcsZipEntry(name: String): Boolean {
        val segments = name.split('/', '\\')
        if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) return false
        val fileName = segments.lastOrNull() ?: return false
        if (fileName.startsWith("._")) return false
        return fileName.lowercase(Locale.ROOT).endsWith(".ics")
    }

    // -------------------------------------------------------------------------
    // URL / SSRF Host Validation
    // -------------------------------------------------------------------------

    private fun isForbiddenHost(rawHost: String): Boolean {
        val unbracketed = rawHost.trim().lowercase(Locale.ROOT).removeSurrounding("[", "]")
        val withoutZone = unbracketed.substringBefore('%')
        val host = withoutZone.trimEnd('.')
        if (host.isEmpty()) return true

        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host == "local" ||
            host.endsWith(".local")
        ) {
            return true
        }

        // IPv6 literal
        if (host.contains(':')) {
            val ipv6Bytes = parseIpv6Bytes(host) ?: return true
            return isForbiddenIpv6(ipv6Bytes)
        }

        // Standard dotted IPv4 literal
        val ipv4 = parseIpv4Bytes(host)
        if (ipv4 != null) {
            return isForbiddenIpv4(ipv4)
        }

        // Reject shorthand/numeric IPv4 encodings (e.g. 2130706433, 0x7f000001, 127.1, 0177.0.0.1)
        val labels = host.split('.')
        if (labels.isNotEmpty() && labels.all { isNumericOrHexLabel(it) }) {
            return true
        }

        return false
    }

    private fun isNumericOrHexLabel(label: String): Boolean {
        if (label.isEmpty()) return false
        if (label.all { it.isDigit() }) return true
        if (label.startsWith("0x") && label.length > 2 && label.substring(2).all { it.isHexDigit() }) return true
        return false
    }

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private fun parseIpv4Bytes(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val p = parts[i]
            if (p.isEmpty() || p.length > 3 || !p.all { it.isDigit() }) return null
            if (p.length > 1 && p.startsWith('0')) return null // octal notation rejected separately
            val value = p.toIntOrNull() ?: return null
            if (value !in 0..255) return null
            octets[i] = value
        }
        return octets
    }

    private fun isForbiddenIpv4(o: IntArray): Boolean {
        val a = o[0]
        val b = o[1]
        return a == 0 ||
            a == 10 ||
            a == 127 ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168)
    }

    private fun parseIpv6Bytes(raw: String): ByteArray? {
        var input = raw
        // Handle embedded trailing IPv4 (e.g. ::ffff:127.0.0.1)
        if (input.contains('.')) {
            val lastColon = input.lastIndexOf(':')
            if (lastColon < 0) return null
            val v4Part = input.substring(lastColon + 1)
            val v4 = parseIpv4Bytes(v4Part) ?: return null
            val hi = (v4[0] shl 8) or v4[1]
            val lo = (v4[2] shl 8) or v4[3]
            input = input.substring(0, lastColon + 1) +
                hi.toString(16) + ":" + lo.toString(16)
        }

        val doubleColonCount = input.split("::").size - 1
        if (doubleColonCount > 1) return null

        val groups = ArrayList<Int>(8)
        if (doubleColonCount == 1) {
            val halves = input.split("::")
            val leftParts = if (halves[0].isEmpty()) emptyList() else halves[0].split(':')
            val rightParts = if (halves[1].isEmpty()) emptyList() else halves[1].split(':')
            val missing = 8 - leftParts.size - rightParts.size
            if (missing < 1) return null
            for (part in leftParts) {
                groups.add(parseHexGroup(part) ?: return null)
            }
            repeat(missing) { groups.add(0) }
            for (part in rightParts) {
                groups.add(parseHexGroup(part) ?: return null)
            }
        } else {
            val parts = input.split(':')
            if (parts.size != 8) return null
            for (part in parts) {
                groups.add(parseHexGroup(part) ?: return null)
            }
        }

        if (groups.size != 8) return null
        val out = ByteArray(16)
        for (i in 0 until 8) {
            out[i * 2] = ((groups[i] ushr 8) and 0xFF).toByte()
            out[i * 2 + 1] = (groups[i] and 0xFF).toByte()
        }
        return out
    }

    private fun parseHexGroup(part: String): Int? {
        if (part.isEmpty() || part.length > 4 || !part.all { it.isHexDigit() }) return null
        return part.toIntOrNull(16)
    }

    private fun isForbiddenIpv6(b: ByteArray): Boolean {
        val allZero = b.all { it == 0.toByte() }
        if (allZero) return true // :: unspecified

        val isLoopback = (0 until 15).all { b[it] == 0.toByte() } && b[15] == 1.toByte()
        if (isLoopback) return true // ::1

        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF

        // fe80::/10 link-local
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true

        // fc00::/7 unique local address (fc00:: .. fdff::)
        if ((b0 and 0xFE) == 0xFC) return true

        // ::ffff:0:0/96 IPv4-mapped IPv6
        val isIpv4Mapped = (0 until 10).all { b[it] == 0.toByte() } &&
            (b[10].toInt() and 0xFF) == 0xFF &&
            (b[11].toInt() and 0xFF) == 0xFF
        if (isIpv4Mapped) {
            val v4 = intArrayOf(
                b[12].toInt() and 0xFF,
                b[13].toInt() and 0xFF,
                b[14].toInt() and 0xFF,
                b[15].toInt() and 0xFF,
            )
            return isForbiddenIpv4(v4)
        }

        return false
    }

    // -------------------------------------------------------------------------
    // RFC 5545 Line Unfolding, Content Line Parsing & Unescaping
    // -------------------------------------------------------------------------

    private fun unfoldLines(icsText: String): List<String> {
        val cleaned = icsText.removePrefix("\uFEFF")
        val rawLines = cleaned.split("\r\n", "\n", "\r")
        val unfolded = ArrayList<String>(rawLines.size)
        for (line in rawLines) {
            if ((line.startsWith(" ") || line.startsWith("\t")) && unfolded.isNotEmpty()) {
                unfolded[unfolded.lastIndex] = unfolded[unfolded.lastIndex] + line.substring(1)
            } else {
                unfolded.add(line)
            }
        }
        return unfolded
    }

    private data class ContentLine(
        val name: String,
        val params: Map<String, String>,
        val value: String,
    )

    private fun parseContentLine(line: String): ContentLine? {
        var inQuotes = false
        var colonIndex = -1
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') {
                inQuotes = !inQuotes
            } else if (c == ':' && !inQuotes) {
                colonIndex = i
                break
            }
        }
        if (colonIndex <= 0) return null

        val header = line.substring(0, colonIndex)
        val value = line.substring(colonIndex + 1)

        val parts = splitUnquoted(header, ';')
        if (parts.isEmpty()) return null
        val name = parts[0].trim().uppercase(Locale.ROOT)
        if (name.isEmpty()) return null

        val params = if (parts.size == 1) {
            emptyMap()
        } else {
            buildMap(parts.size - 1) {
                for (i in 1 until parts.size) {
                    val token = parts[i]
                    val eqIdx = token.indexOf('=')
                    if (eqIdx > 0) {
                        val pName = token.substring(0, eqIdx).trim().uppercase(Locale.ROOT)
                        val pVal = token.substring(eqIdx + 1).trim().removeSurrounding("\"")
                        if (pName.isNotEmpty()) {
                            put(pName, pVal)
                        }
                    }
                }
            }
        }

        return ContentLine(name = name, params = params, value = value)
    }

    private fun splitUnquoted(text: String, delimiter: Char): List<String> {
        val result = ArrayList<String>()
        var inQuotes = false
        var start = 0
        for (i in text.indices) {
            val c = text[i]
            if (c == '"') {
                inQuotes = !inQuotes
            } else if (c == delimiter && !inQuotes) {
                result.add(text.substring(start, i))
                start = i + 1
            }
        }
        result.add(text.substring(start))
        return result
    }

    private fun unescapeText(raw: String): String {
        if (!raw.contains('\\')) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n', 'N' -> sb.append('\n')
                    ',' -> sb.append(',')
                    ';' -> sb.append(';')
                    '\\' -> sb.append('\\')
                    else -> {
                        sb.append('\\')
                        sb.append(next)
                    }
                }
                i += 2
            } else {
                sb.append(c)
                i += 1
            }
        }
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // Date/Time, Timezone & Duration Parsing
    // -------------------------------------------------------------------------

    private data class ParsedDateTime(
        val utcMs: Long,
        val isDateOnly: Boolean,
        val localDate: LocalDate,
        val localDateTime: LocalDateTime,
        val zoneId: ZoneId,
    )

    private fun resolveZoneId(rawTzid: String, fallbackZoneId: ZoneId): ZoneId {
        val cleaned = rawTzid.trim().removeSurrounding("\"")
        if (cleaned.isEmpty()) return fallbackZoneId

        WINDOWS_TO_IANA_ZONES[cleaned.lowercase(Locale.ROOT)]?.let { iana ->
            runCatching { ZoneId.of(iana) }.getOrNull()?.let { return it }
        }

        runCatching { ZoneId.of(cleaned) }.getOrNull()?.let { return it }

        // Handle vendor prefixes like "/mozilla.org/20050126_1/America/New_York"
        if (cleaned.startsWith("/")) {
            val segments = cleaned.trimStart('/').split('/')
            if (segments.size >= 2) {
                val tailTwo = "${segments[segments.size - 2]}/${segments[segments.size - 1]}"
                runCatching { ZoneId.of(tailTwo) }.getOrNull()?.let { return it }
            }
            if (segments.size >= 3) {
                val tailThree = "${segments[segments.size - 3]}/${segments[segments.size - 2]}/${segments[segments.size - 1]}"
                runCatching { ZoneId.of(tailThree) }.getOrNull()?.let { return it }
            }
        }

        return fallbackZoneId
    }

    private fun parseDateTime(
        rawValue: String,
        params: Map<String, String>,
        fallbackZoneId: ZoneId,
    ): ParsedDateTime? {
        val value = rawValue.trim()
        if (value.isEmpty()) return null

        val explicitDate = params["VALUE"]?.equals("DATE", ignoreCase = true) == true
        val looksLikeDateOnly = value.length == 8 && value.all { it.isDigit() }
        if (explicitDate || looksLikeDateOnly) {
            val digits = value.take(8)
            val date = parseBasicLocalDate(digits) ?: return null
            val utcMs = date.atStartOfDay(fallbackZoneId).toInstant().toEpochMilli()
            return ParsedDateTime(
                utcMs = utcMs,
                isDateOnly = true,
                localDate = date,
                localDateTime = date.atStartOfDay(),
                zoneId = fallbackZoneId,
            )
        }

        val isUtc = value.endsWith("Z", ignoreCase = true)
        val core = if (isUtc) value.dropLast(1) else value
        val ldt = parseBasicLocalDateTime(core) ?: return null
        val zone = when {
            isUtc -> ZoneOffset.UTC
            params.containsKey("TZID") -> resolveZoneId(params.getValue("TZID"), fallbackZoneId)
            else -> fallbackZoneId
        }
        val utcMs = ldt.atZone(zone).toInstant().toEpochMilli()
        return ParsedDateTime(
            utcMs = utcMs,
            isDateOnly = false,
            localDate = ldt.toLocalDate(),
            localDateTime = ldt,
            zoneId = zone,
        )
    }

    private fun parseBasicLocalDate(digits: String): LocalDate? {
        if (digits.length != 8 || !digits.all { it.isDigit() }) return null
        return runCatching {
            LocalDate.of(
                digits.substring(0, 4).toInt(),
                digits.substring(4, 6).toInt(),
                digits.substring(6, 8).toInt(),
            )
        }.getOrNull()
    }

    private fun parseBasicLocalDateTime(raw: String): LocalDateTime? {
        // Basic RFC 5545 format: yyyyMMdd'T'HHmmss (also tolerate missing seconds yyyyMMdd'T'HHmm)
        val tIndex = raw.indexOf('T').takeIf { it >= 0 } ?: raw.indexOf('t')
        if (tIndex != 8) return null
        val date = parseBasicLocalDate(raw.substring(0, 8)) ?: return null
        val timePart = raw.substring(9)
        if (!timePart.all { it.isDigit() }) return null
        return runCatching {
            when (timePart.length) {
                6 -> LocalDateTime.of(
                    date.year,
                    date.monthValue,
                    date.dayOfMonth,
                    timePart.substring(0, 2).toInt(),
                    timePart.substring(2, 4).toInt(),
                    timePart.substring(4, 6).toInt(),
                )
                4 -> LocalDateTime.of(
                    date.year,
                    date.monthValue,
                    date.dayOfMonth,
                    timePart.substring(0, 2).toInt(),
                    timePart.substring(2, 4).toInt(),
                    0,
                )
                else -> null
            }
        }.getOrNull()
    }

    private fun parseDurationMs(raw: String): Long? {
        val match = DURATION_REGEX.matchEntire(raw.trim()) ?: return null
        val sign = if (match.groupValues[1] == "-") -1L else 1L
        val weeks = match.groupValues[2].toLongOrNull()
        val days = match.groupValues[3].toLongOrNull()
        val hours = match.groupValues[4].toLongOrNull()
        val minutes = match.groupValues[5].toLongOrNull()
        val seconds = match.groupValues[6].toLongOrNull()

        if (weeks == null && days == null && hours == null && minutes == null && seconds == null) {
            return null
        }

        val totalSeconds = (weeks ?: 0L) * 7L * 86_400L +
            (days ?: 0L) * 86_400L +
            (hours ?: 0L) * 3_600L +
            (minutes ?: 0L) * 60L +
            (seconds ?: 0L)
        return sign * totalSeconds * 1_000L
    }

    private fun computeEndUtcMs(
        startDt: ParsedDateTime,
        dtEndLine: ContentLine?,
        durationRaw: String?,
        fallbackZoneId: ZoneId,
    ): Long {
        if (dtEndLine != null) {
            val endDt = parseDateTime(dtEndLine.value, dtEndLine.params, fallbackZoneId)
            if (endDt != null) {
                if (startDt.isDateOnly && endDt.utcMs <= startDt.utcMs) {
                    return startDt.localDate.plusDays(1)
                        .atStartOfDay(startDt.zoneId)
                        .toInstant()
                        .toEpochMilli()
                }
                return endDt.utcMs.coerceAtLeast(startDt.utcMs)
            }
        }

        if (!durationRaw.isNullOrBlank()) {
            val durationMs = parseDurationMs(durationRaw)
            if (durationMs != null && durationMs >= 0L) {
                if (startDt.isDateOnly) {
                    val wholeDays = (durationMs / 86_400_000L).coerceAtLeast(1L)
                    return startDt.localDate.plusDays(wholeDays)
                        .atStartOfDay(startDt.zoneId)
                        .toInstant()
                        .toEpochMilli()
                }
                return startDt.utcMs + durationMs
            }
        }

        return if (startDt.isDateOnly) {
            startDt.localDate.plusDays(1)
                .atStartOfDay(startDt.zoneId)
                .toInstant()
                .toEpochMilli()
        } else {
            startDt.utcMs
        }
    }

    // -------------------------------------------------------------------------
    // Bounded RFC 5545 RRULE Expansion
    // -------------------------------------------------------------------------

    private data class ByDaySpec(
        val ordinal: Int?,
        val dayOfWeek: DayOfWeek,
    )

    private data class ParsedRRule(
        val freq: String,
        val interval: Int,
        val count: Int?,
        val untilUtcMs: Long?,
        val byDays: List<ByDaySpec>,
        val byMonthDays: List<Int>,
        val weekStart: DayOfWeek,
    )

    private fun parseRRule(rruleRaw: String, eventZone: ZoneId): ParsedRRule? {
        val parts = rruleRaw.split(';')
        val kv = HashMap<String, String>()
        for (part in parts) {
            val eq = part.indexOf('=')
            if (eq > 0) {
                val k = part.substring(0, eq).trim().uppercase(Locale.ROOT)
                val v = part.substring(eq + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    kv[k] = v
                }
            }
        }

        val freq = kv["FREQ"]?.uppercase(Locale.ROOT) ?: return null
        if (freq !in setOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")) return null

        val interval = kv["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val count = kv["COUNT"]?.toIntOrNull()?.takeIf { it > 0 }
        val untilUtcMs = kv["UNTIL"]?.let { parseUntilUtcMs(it, eventZone) }

        val byDays = kv["BYDAY"]
            ?.split(',')
            ?.mapNotNull { token ->
                val m = BYDAY_TOKEN_REGEX.matchEntire(token.trim()) ?: return@mapNotNull null
                val ord = m.groupValues[1].takeIf { it.isNotEmpty() }?.toIntOrNull()
                val dow = parseIcsDayOfWeek(m.groupValues[2]) ?: return@mapNotNull null
                ByDaySpec(ordinal = ord, dayOfWeek = dow)
            }
            ?: emptyList()

        val byMonthDays = kv["BYMONTHDAY"]
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?: emptyList()

        val weekStart = kv["WKST"]?.let(::parseIcsDayOfWeek) ?: DayOfWeek.MONDAY

        return ParsedRRule(
            freq = freq,
            interval = interval,
            count = count,
            untilUtcMs = untilUtcMs,
            byDays = byDays,
            byMonthDays = byMonthDays,
            weekStart = weekStart,
        )
    }

    private fun parseUntilUtcMs(rawUntil: String, eventZone: ZoneId): Long? {
        val parsed = parseDateTime(rawUntil, emptyMap(), eventZone) ?: return null
        return if (parsed.isDateOnly) {
            // Inclusive through the end of the UNTIL calendar date
            parsed.localDate.plusDays(1)
                .atStartOfDay(eventZone)
                .toInstant()
                .toEpochMilli() - 1L
        } else {
            parsed.utcMs
        }
    }

    private fun parseIcsDayOfWeek(code: String): DayOfWeek? = when (code.uppercase(Locale.ROOT)) {
        "MO" -> DayOfWeek.MONDAY
        "TU" -> DayOfWeek.TUESDAY
        "WE" -> DayOfWeek.WEDNESDAY
        "TH" -> DayOfWeek.THURSDAY
        "FR" -> DayOfWeek.FRIDAY
        "SA" -> DayOfWeek.SATURDAY
        "SU" -> DayOfWeek.SUNDAY
        else -> null
    }

    private fun expandRRule(
        baseUid: String,
        title: String,
        description: String?,
        location: String?,
        calendarName: String?,
        startDt: ParsedDateTime,
        endUtcMs: Long,
        rruleRaw: String,
        excludedUtcMs: Set<Long>,
        excludedDates: Set<LocalDate>,
        windowStartUtcMs: Long,
        windowEndUtcMs: Long,
        fallbackZoneId: ZoneId,
    ): List<ParsedCalendarEvent> {
        val rule = parseRRule(rruleRaw, startDt.zoneId)
        if (rule == null) {
            return if (intersectsWindow(startDt.utcMs, endUtcMs, windowStartUtcMs, windowEndUtcMs)) {
                listOf(
                    ParsedCalendarEvent(
                        uid = baseUid,
                        title = title,
                        description = description,
                        location = location,
                        calendarName = calendarName,
                        startUtcMs = startDt.utcMs,
                        endUtcMs = endUtcMs,
                        isAllDay = startDt.isDateOnly,
                    ),
                )
            } else {
                emptyList()
            }
        }

        val eventZone = startDt.zoneId
        val startDate = startDt.localDate
        val startTime = startDt.localDateTime.toLocalTime()
        val durationMs = (endUtcMs - startDt.utcMs).coerceAtLeast(0L)
        val allDaySpanDays = if (startDt.isDateOnly) {
            val endDate = Instant.ofEpochMilli(endUtcMs).atZone(eventZone).toLocalDate()
            ChronoUnit.DAYS.between(startDate, endDate).coerceAtLeast(1L)
        } else {
            0L
        }

        val effectiveEndBoundUtcMs = if (rule.untilUtcMs != null) {
            minOf(windowEndUtcMs, rule.untilUtcMs)
        } else {
            windowEndUtcMs
        }
        if (effectiveEndBoundUtcMs < startDt.utcMs) return emptyList()

        // Earliest start date whose occurrence could still intersect [windowStartUtcMs, windowEndUtcMs]
        val earliestRelevantUtcMs = (windowStartUtcMs - durationMs - 86_400_000L).coerceAtLeast(0L)
        val earliestRelevantDate = Instant.ofEpochMilli(earliestRelevantUtcMs).atZone(eventZone).toLocalDate()

        val occurrences = ArrayList<ParsedCalendarEvent>()
        var totalGeneratedCount = 0

        fun processCandidateDate(candidateDate: LocalDate): Boolean {
            if (candidateDate.isBefore(startDate)) return true

            val occStartUtcMs = if (startDt.isDateOnly) {
                candidateDate.atStartOfDay(eventZone).toInstant().toEpochMilli()
            } else {
                candidateDate.atTime(startTime).atZone(eventZone).toInstant().toEpochMilli()
            }

            if (rule.untilUtcMs != null && occStartUtcMs > rule.untilUtcMs) return false
            if (occStartUtcMs > windowEndUtcMs) return false

            totalGeneratedCount += 1
            if (rule.count != null && totalGeneratedCount > rule.count) return false

            val occEndUtcMs = if (startDt.isDateOnly) {
                candidateDate.plusDays(allDaySpanDays).atStartOfDay(eventZone).toInstant().toEpochMilli()
            } else {
                occStartUtcMs + durationMs
            }

            val isExcluded = occStartUtcMs in excludedUtcMs ||
                (startDt.isDateOnly && candidateDate in excludedDates)

            if (!isExcluded && intersectsWindow(occStartUtcMs, occEndUtcMs, windowStartUtcMs, windowEndUtcMs)) {
                occurrences.add(
                    ParsedCalendarEvent(
                        uid = "$baseUid#$occStartUtcMs",
                        title = title,
                        description = description,
                        location = location,
                        calendarName = calendarName,
                        startUtcMs = occStartUtcMs,
                        endUtcMs = occEndUtcMs,
                        isAllDay = startDt.isDateOnly,
                    ),
                )
                if (occurrences.size >= MAX_EXPANDED_OCCURRENCES_PER_EVENT) return false
            }

            if (rule.count != null && totalGeneratedCount >= rule.count) return false
            return true
        }

        when (rule.freq) {
            "DAILY" -> {
                val allowedDays = rule.byDays.map { it.dayOfWeek }.toSet()
                var currentDate = startDate
                if (rule.count == null && currentDate.isBefore(earliestRelevantDate)) {
                    val gapDays = ChronoUnit.DAYS.between(currentDate, earliestRelevantDate)
                    val skipSteps = (gapDays / rule.interval.toLong()).coerceAtLeast(0L)
                    currentDate = currentDate.plusDays(skipSteps * rule.interval.toLong())
                }
                var periods = 0
                while (periods < MAX_RECURRENCE_SCAN_PERIODS) {
                    periods += 1
                    if (allowedDays.isEmpty() || currentDate.dayOfWeek in allowedDays) {
                        if (!processCandidateDate(currentDate)) break
                    } else {
                        val probeUtcMs = currentDate.atStartOfDay(eventZone).toInstant().toEpochMilli()
                        if (probeUtcMs > effectiveEndBoundUtcMs + 86_400_000L) break
                    }
                    currentDate = currentDate.plusDays(rule.interval.toLong())
                }
            }

            "WEEKLY" -> {
                val allowedDays = if (rule.byDays.isNotEmpty()) {
                    rule.byDays.map { it.dayOfWeek }.toSet()
                } else {
                    setOf(startDate.dayOfWeek)
                }
                var weekStart = startDate.with(TemporalAdjusters.previousOrSame(rule.weekStart))
                if (rule.count == null && weekStart.plusDays(6).isBefore(earliestRelevantDate)) {
                    val gapWeeks = ChronoUnit.WEEKS.between(weekStart, earliestRelevantDate)
                    val skipSteps = (gapWeeks / rule.interval.toLong()).coerceAtLeast(0L)
                    weekStart = weekStart.plusWeeks(skipSteps * rule.interval.toLong())
                }
                var periods = 0
                outer@ while (periods < MAX_RECURRENCE_SCAN_PERIODS) {
                    periods += 1
                    for (offset in 0L..6L) {
                        val candidate = weekStart.plusDays(offset)
                        if (candidate.dayOfWeek in allowedDays) {
                            if (!processCandidateDate(candidate)) break@outer
                        }
                    }
                    val nextWeekStart = weekStart.plusWeeks(rule.interval.toLong())
                    val probeUtcMs = nextWeekStart.atStartOfDay(eventZone).toInstant().toEpochMilli()
                    if (probeUtcMs > effectiveEndBoundUtcMs + 86_400_000L) break
                    weekStart = nextWeekStart
                }
            }

            "MONTHLY" -> {
                var ym = YearMonth.from(startDate)
                if (rule.count == null && ym.atEndOfMonth().isBefore(earliestRelevantDate)) {
                    val gapMonths = ChronoUnit.MONTHS.between(ym, YearMonth.from(earliestRelevantDate))
                    val skipSteps = (gapMonths / rule.interval.toLong()).coerceAtLeast(0L)
                    ym = ym.plusMonths(skipSteps * rule.interval.toLong())
                }
                var periods = 0
                outer@ while (periods < MAX_RECURRENCE_SCAN_PERIODS) {
                    periods += 1
                    val monthDates = resolveMonthlyCandidateDates(ym, startDate.dayOfMonth, rule)
                    for (candidate in monthDates) {
                        if (!processCandidateDate(candidate)) break@outer
                    }
                    val nextYm = ym.plusMonths(rule.interval.toLong())
                    val probeUtcMs = nextYm.atDay(1).atStartOfDay(eventZone).toInstant().toEpochMilli()
                    if (probeUtcMs > effectiveEndBoundUtcMs + 86_400_000L) break
                    ym = nextYm
                }
            }

            "YEARLY" -> {
                var year = startDate.year
                if (rule.count == null && year < earliestRelevantDate.year) {
                    val gapYears = (earliestRelevantDate.year - year).toLong()
                    val skipSteps = (gapYears / rule.interval.toLong()).coerceAtLeast(0L)
                    year += (skipSteps * rule.interval.toLong()).toInt()
                }
                var periods = 0
                while (periods < MAX_RECURRENCE_SCAN_PERIODS) {
                    periods += 1
                    val ym = YearMonth.of(year, startDate.monthValue)
                    if (startDate.dayOfMonth <= ym.lengthOfMonth()) {
                        val candidate = ym.atDay(startDate.dayOfMonth)
                        if (!processCandidateDate(candidate)) break
                    }
                    year += rule.interval
                    val probeUtcMs = LocalDate.of(year, 1, 1).atStartOfDay(eventZone).toInstant().toEpochMilli()
                    if (probeUtcMs > effectiveEndBoundUtcMs + 86_400_000L) break
                }
            }
        }

        return occurrences
    }

    private fun resolveMonthlyCandidateDates(
        ym: YearMonth,
        defaultDayOfMonth: Int,
        rule: ParsedRRule,
    ): List<LocalDate> {
        if (rule.byDays.isNotEmpty()) {
            val matches = sortedSetOf<LocalDate>()
            for (spec in rule.byDays) {
                val allOfDay = (1..ym.lengthOfMonth())
                    .map { ym.atDay(it) }
                    .filter { it.dayOfWeek == spec.dayOfWeek }
                val ord = spec.ordinal
                when {
                    ord == null -> matches.addAll(allOfDay)
                    ord > 0 && ord <= allOfDay.size -> matches.add(allOfDay[ord - 1])
                    ord < 0 && -ord <= allOfDay.size -> matches.add(allOfDay[allOfDay.size + ord])
                }
            }
            return matches.toList()
        }

        if (rule.byMonthDays.isNotEmpty()) {
            val matches = sortedSetOf<LocalDate>()
            val len = ym.lengthOfMonth()
            for (d in rule.byMonthDays) {
                val resolved = if (d > 0) d else len + 1 + d
                if (resolved in 1..len) {
                    matches.add(ym.atDay(resolved))
                }
            }
            return matches.toList()
        }

        return if (defaultDayOfMonth <= ym.lengthOfMonth()) {
            listOf(ym.atDay(defaultDayOfMonth))
        } else {
            emptyList()
        }
    }

    private fun intersectsWindow(
        startUtcMs: Long,
        endUtcMs: Long,
        windowStartUtcMs: Long,
        windowEndUtcMs: Long,
    ): Boolean = if (endUtcMs > startUtcMs) {
        endUtcMs > windowStartUtcMs && startUtcMs <= windowEndUtcMs
    } else {
        startUtcMs in windowStartUtcMs..windowEndUtcMs
    }

    // -------------------------------------------------------------------------
    // Raw VEVENT accumulator
    // -------------------------------------------------------------------------

    private class MutableRawEvent {
        var uid: String? = null
        var summary: String? = null
        var description: String? = null
        var location: String? = null
        var status: String? = null
        var dtStart: ContentLine? = null
        var dtEnd: ContentLine? = null
        var durationRaw: String? = null
        var rruleRaw: String? = null
        val exdates: MutableList<ContentLine> = ArrayList()
        var recurrenceId: ContentLine? = null

        fun toImmutable(): RawVEvent = RawVEvent(
            uid = uid,
            summary = summary,
            description = description,
            location = location,
            status = status,
            dtStart = dtStart,
            dtEnd = dtEnd,
            durationRaw = durationRaw,
            rruleRaw = rruleRaw,
            exdates = exdates.toList(),
            recurrenceId = recurrenceId,
        )
    }

    private data class RawVEvent(
        val uid: String?,
        val summary: String?,
        val description: String?,
        val location: String?,
        val status: String?,
        val dtStart: ContentLine?,
        val dtEnd: ContentLine?,
        val durationRaw: String?,
        val rruleRaw: String?,
        val exdates: List<ContentLine>,
        val recurrenceId: ContentLine?,
    )
}
