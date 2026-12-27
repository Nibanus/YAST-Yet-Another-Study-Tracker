package com.nibanus.studytracker.core.model.calendar

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test

class IcsCalendarParserTest {

    private val utc: ZoneId = ZoneOffset.UTC

    private fun utcMs(iso: String): Long = Instant.parse(iso).toEpochMilli()

    private fun buildZip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    // -------------------------------------------------------------------------
    // CalendarDateWindow bounds
    // -------------------------------------------------------------------------

    @Test
    fun dateWindow_thisMonth_spansFirstDayMidnightToEndOfMonthMillis() {
        val zone = ZoneId.of("Asia/Bangkok")
        val midMonth = LocalDateTime.of(2026, 2, 15, 14, 30, 0).atZone(zone).toInstant().toEpochMilli()
        val (start, end) = CalendarDateWindow.THIS_MONTH.resolveBoundsUtcMs(midMonth, zone)

        val expectedStart = LocalDateTime.of(2026, 2, 1, 0, 0, 0).atZone(zone).toInstant().toEpochMilli()
        val expectedEnd = LocalDateTime.of(2026, 3, 1, 0, 0, 0).atZone(zone).toInstant().toEpochMilli() - 1L
        assertThat(start).isEqualTo(expectedStart)
        assertThat(end).isEqualTo(expectedEnd)
    }

    @Test
    fun dateWindow_rollingWindows_subtractPastAndAddFutureDays() {
        val now = utcMs("2026-06-15T12:00:00Z")
        val dayMs = 86_400_000L

        val (s30, e30) = CalendarDateWindow.PAST_30_TO_NEXT_30.resolveBoundsUtcMs(now, utc)
        assertThat(s30).isEqualTo(now - 30L * dayMs)
        assertThat(e30).isEqualTo(now + 30L * dayMs)

        val (s90, e90) = CalendarDateWindow.PAST_90_TO_NEXT_90.resolveBoundsUtcMs(now, utc)
        assertThat(s90).isEqualTo(now - 90L * dayMs)
        assertThat(e90).isEqualTo(now + 90L * dayMs)

        val (sYr, eYr) = CalendarDateWindow.PAST_365_TO_NEXT_180.resolveBoundsUtcMs(now, utc)
        assertThat(sYr).isEqualTo(now - 365L * dayMs)
        assertThat(eYr).isEqualTo(now + 180L * dayMs)
    }

    // -------------------------------------------------------------------------
    // URL Validation & SSRF protection
    // -------------------------------------------------------------------------

    @Test
    fun validateUrl_acceptsHttpsAndNormalizesWebcal() {
        val googleUrl = "  https://calendar.google.com/calendar/ical/user%40gmail.com/private-abc123/basic.ics  "
        val res1 = IcsCalendarParser.validateAndNormalizeIcalUrl(googleUrl)
        assertThat(res1.isSuccess).isTrue()
        assertThat(res1.getOrThrow())
            .isEqualTo("https://calendar.google.com/calendar/ical/user%40gmail.com/private-abc123/basic.ics")

        val webcalUrl = "WEBCAL://p01-caldav.icloud.com/published/2/token?foo=bar"
        val res2 = IcsCalendarParser.validateAndNormalizeIcalUrl(webcalUrl)
        assertThat(res2.isSuccess).isTrue()
        assertThat(res2.getOrThrow())
            .isEqualTo("https://p01-caldav.icloud.com/published/2/token?foo=bar")
    }

    @Test
    fun validateUrl_rejectsInsecureSchemesAndEmbeddedCredentials() {
        val badUrls = listOf(
            "",
            "   ",
            "http://calendar.google.com/basic.ics",
            "file:///etc/passwd",
            "ftp://example.com/cal.ics",
            "javascript:alert(1)",
            "https://user:secret@calendar.google.com/basic.ics",
            "https://user@calendar.google.com/basic.ics",
            "https:///basic.ics",
            "https://calendar.google.com/has space.ics",
        )
        for (url in badUrls) {
            val result = IcsCalendarParser.validateAndNormalizeIcalUrl(url)
            assertThat(result.isFailure).isTrue()
        }
    }

    @Test
    fun validateUrl_rejectsLocalhostPrivateIpv4AndIpv6SsrfTargets() {
        val blockedHosts = listOf(
            "https://localhost/cal.ics",
            "https://api.localhost/cal.ics",
            "https://my-mac.local/cal.ics",
            "https://127.0.0.1/cal.ics",
            "https://127.255.0.1/cal.ics",
            "https://10.0.0.5/cal.ics",
            "https://0.0.0.0/cal.ics",
            "https://169.254.169.254/latest/meta-data",
            "https://172.16.0.1/cal.ics",
            "https://172.31.255.254/cal.ics",
            "https://192.168.1.10/cal.ics",
            "https://[::1]/cal.ics",
            "https://[::]/cal.ics",
            "https://[fe80::1]/cal.ics",
            "https://[fc00::1234]/cal.ics",
            "https://[fd12:3456:789a::1]/cal.ics",
            "https://[::ffff:127.0.0.1]/cal.ics",
            "https://[::ffff:192.168.0.1]/cal.ics",
            "https://2130706433/cal.ics",
            "https://127.1/cal.ics",
        )
        for (url in blockedHosts) {
            val result = IcsCalendarParser.validateAndNormalizeIcalUrl(url)
            assertThat(result.isFailure).isTrue()
        }

        // Public IPv4 adjacent to 172.16..31 range should remain allowed
        assertThat(IcsCalendarParser.validateAndNormalizeIcalUrl("https://172.15.0.1/cal.ics").isSuccess).isTrue()
        assertThat(IcsCalendarParser.validateAndNormalizeIcalUrl("https://172.32.0.1/cal.ics").isSuccess).isTrue()
    }

    // -------------------------------------------------------------------------
    // Bytes & ZIP Extraction
    // -------------------------------------------------------------------------

    @Test
    fun extractIcsDocuments_handlesPlainIcsWithUtf8BomAndValidatesContent() {
        val ics = "\uFEFFBEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:1\r\nDTSTART:20260501T090000Z\r\nSUMMARY:Test\r\nEND:VEVENT\r\nEND:VCALENDAR"
        val res = IcsCalendarParser.extractIcsDocumentsFromBytes(
            ics.toByteArray(StandardCharsets.UTF_8),
            fileNameHint = "study.ics",
        )
        assertThat(res.isSuccess).isTrue()
        val docs = res.getOrThrow()
        assertThat(docs).hasSize(1)
        assertThat(docs[0].first).isEqualTo("study.ics")
        assertThat(docs[0].second.startsWith("BEGIN:VCALENDAR")).isTrue()

        assertThat(IcsCalendarParser.extractIcsDocumentsFromBytes(ByteArray(0)).isFailure).isTrue()
        assertThat(
            IcsCalendarParser.extractIcsDocumentsFromBytes("not a calendar".toByteArray()).isFailure,
        ).isTrue()
    }

    @Test
    fun extractIcsDocuments_extractsMultipleCalendarsFromGoogleZipAndSkipsNonIcs() {
        val cal1 = "BEGIN:VCALENDAR\r\nX-WR-CALNAME:Lectures\r\nBEGIN:VEVENT\r\nUID:1\r\nEND:VEVENT\r\nEND:VCALENDAR"
        val cal2 = "BEGIN:VCALENDAR\r\nX-WR-CALNAME:Exams\r\nBEGIN:VEVENT\r\nUID:2\r\nEND:VEVENT\r\nEND:VCALENDAR"
        val zipBytes = buildZip(
            listOf(
                "README.txt" to "ignore me".toByteArray(),
                "__MACOSX/._Lectures.ics" to cal1.toByteArray(),
                "user@gmail.com.ics" to cal1.toByteArray(),
                "subdir/exams.ics" to cal2.toByteArray(),
            ),
        )

        val res = IcsCalendarParser.extractIcsDocumentsFromBytes(zipBytes)
        assertThat(res.isSuccess).isTrue()
        val docs = res.getOrThrow()
        assertThat(docs.map { it.first }).containsExactly("user@gmail.com.ics", "subdir/exams.ics").inOrder()
    }

    @Test
    fun extractIcsDocuments_rejectsZipSlipPathTraversalAndOversizedUncompressedZip() {
        val validIcs = "BEGIN:VCALENDAR\r\nEND:VCALENDAR".toByteArray()
        val slipZip = buildZip(listOf("../evil.ics" to validIcs))
        assertThat(IcsCalendarParser.extractIcsDocumentsFromBytes(slipZip).isFailure).isTrue()

        val nestedSlipZip = buildZip(listOf("ok/../../evil.ics" to validIcs))
        assertThat(IcsCalendarParser.extractIcsDocumentsFromBytes(nestedSlipZip).isFailure).isTrue()

        val absSlipZip = buildZip(listOf("/etc/evil.ics" to validIcs))
        assertThat(IcsCalendarParser.extractIcsDocumentsFromBytes(absSlipZip).isFailure).isTrue()

        // Highly compressible bomb slightly over MAX_ICAL_BYTES uncompressed
        val bombHeader = "BEGIN:VCALENDAR\r\n".toByteArray()
        val bombPayload = ByteArray(IcsCalendarParser.MAX_ICAL_BYTES + 1024) { 'A'.code.toByte() }
        System.arraycopy(bombHeader, 0, bombPayload, 0, bombHeader.size)
        val bombZip = buildZip(listOf("bomb.ics" to bombPayload))
        assertThat(bombZip.size).isLessThan(IcsCalendarParser.MAX_ICAL_BYTES)
        assertThat(IcsCalendarParser.extractIcsDocumentsFromBytes(bombZip).isFailure).isTrue()
    }

    // -------------------------------------------------------------------------
    // RFC 5545 Unfolding, Escaping, VALARM Isolation, Timezones, Duration
    // -------------------------------------------------------------------------

    @Test
    fun parseIcs_unfoldsLinesUnescapesTextAndIsolatesValarmSubBlocks() {
        val ics = buildString {
            append("BEGIN:VCALENDAR\r\n")
            append("VERSION:2.0\r\n")
            append("X-WR-CALNAME:Fall\\, Semester\\; 2026\r\n")
            append("BEGIN:VEVENT\r\n")
            append("UID:evt-unfold-1\r\n")
            append("DTSTART:20260510T090000Z\r\n")
            append("DURATION:PT1H30M\r\n")
            append("SUMMARY:Linear Algebra\\, Ch. 4\r\n")
            append("  & Eigenvalues\r\n")
            append("\tReview\r\n")
            append("DESCRIPTION:Line 1\\nLine 2\\NLiteral backslash-n: \\\\n and semi\\;\r\n")
            append("LOCATION:Room 302\\, Science Hall\r\n")
            append("BEGIN:VALARM\r\n")
            append("ACTION:DISPLAY\r\n")
            append("TRIGGER:-PT15M\r\n")
            append("DURATION:PT5M\r\n")
            append("SUMMARY:ALARM SUMMARY MUST NOT OVERWRITE\r\n")
            append("DESCRIPTION:ALARM DESC MUST NOT OVERWRITE\r\n")
            append("END:VALARM\r\n")
            append("END:VEVENT\r\n")
            append("BEGIN:VEVENT\r\n")
            append("UID:evt-cancelled\r\n")
            append("STATUS:CANCELLED\r\n")
            append("DTSTART:20260510T120000Z\r\n")
            append("DTEND:20260510T130000Z\r\n")
            append("SUMMARY:Cancelled Class\r\n")
            append("END:VEVENT\r\n")
            append("END:VCALENDAR\r\n")
        }

        val events = IcsCalendarParser.parseIcs(
            icsText = ics,
            windowStartUtcMs = utcMs("2026-05-01T00:00:00Z"),
            windowEndUtcMs = utcMs("2026-05-31T23:59:59Z"),
            fallbackZoneId = utc,
        )

        assertThat(events).hasSize(1)
        val event = events.single()
        assertThat(event.uid).isEqualTo("evt-unfold-1")
        assertThat(event.calendarName).isEqualTo("Fall, Semester; 2026")
        assertThat(event.title).isEqualTo("Linear Algebra, Ch. 4 & EigenvaluesReview")
        assertThat(event.description).isEqualTo("Line 1\nLine 2\nLiteral backslash-n: \\n and semi;")
        assertThat(event.location).isEqualTo("Room 302, Science Hall")
        assertThat(event.startUtcMs).isEqualTo(utcMs("2026-05-10T09:00:00Z"))
        assertThat(event.endUtcMs).isEqualTo(utcMs("2026-05-10T10:30:00Z"))
        assertThat(event.durationMs).isEqualTo(90L * 60_000L)
        assertThat(event.isAllDay).isFalse()
    }

    @Test
    fun parseIcs_supportsUtcIanaWindowsTzidFloatingAndAllDayFormats() {
        val fallbackZone = ZoneId.of("Asia/Tokyo") // UTC+9
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            UID:tz-bangkok
            DTSTART;TZID="SE Asia Standard Time":20260512T140000
            DTEND;TZID="SE Asia Standard Time":20260512T153000
            SUMMARY:Bangkok Class
            END:VEVENT
            BEGIN:VEVENT
            UID:tz-ny
            DTSTART;TZID=America/New_York:20260512T090000
            DURATION:PT45M
            SUMMARY:New York EDT Seminar
            END:VEVENT
            BEGIN:VEVENT
            UID:tz-floating
            DTSTART:20260512T180000
            DTEND:20260512T190000
            SUMMARY:Floating Local Study
            END:VEVENT
            BEGIN:VEVENT
            UID:tz-unknown
            DTSTART;TZID=Mars/Olympus:20260512T200000
            DTEND:20260512T210000
            SUMMARY:Unknown TZ Fallback
            END:VEVENT
            BEGIN:VEVENT
            UID:all-day-omitted-end
            DTSTART;VALUE=DATE:20260513
            SUMMARY:Final Exam Day
            END:VEVENT
            BEGIN:VEVENT
            UID:all-day-bare-8-digit
            DTSTART:20260514
            DTEND:20260516
            SUMMARY:Two Day Retreat
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val events = IcsCalendarParser.parseIcs(
            icsText = ics,
            windowStartUtcMs = utcMs("2026-05-01T00:00:00Z"),
            windowEndUtcMs = utcMs("2026-05-31T23:59:59Z"),
            fallbackZoneId = fallbackZone,
            fallbackCalendarName = "Fallback Cal",
        )

        assertThat(events).hasSize(6)
        val byUid = events.associateBy { it.uid }

        // SE Asia Standard Time = Asia/Bangkok (UTC+7): 14:00+07 = 07:00Z
        assertThat(byUid.getValue("tz-bangkok").startUtcMs).isEqualTo(utcMs("2026-05-12T07:00:00Z"))
        assertThat(byUid.getValue("tz-bangkok").endUtcMs).isEqualTo(utcMs("2026-05-12T08:30:00Z"))
        assertThat(byUid.getValue("tz-bangkok").calendarName).isEqualTo("Fallback Cal")

        // America/New_York in May is EDT (UTC-4): 09:00-04 = 13:00Z, +45m = 13:45Z
        assertThat(byUid.getValue("tz-ny").startUtcMs).isEqualTo(utcMs("2026-05-12T13:00:00Z"))
        assertThat(byUid.getValue("tz-ny").endUtcMs).isEqualTo(utcMs("2026-05-12T13:45:00Z"))

        // Floating uses Tokyo (UTC+9): 18:00+09 = 09:00Z
        assertThat(byUid.getValue("tz-floating").startUtcMs).isEqualTo(utcMs("2026-05-12T09:00:00Z"))
        assertThat(byUid.getValue("tz-floating").endUtcMs).isEqualTo(utcMs("2026-05-12T10:00:00Z"))

        // Unknown TZ falls back to Tokyo (UTC+9): 20:00+09 = 11:00Z
        assertThat(byUid.getValue("tz-unknown").startUtcMs).isEqualTo(utcMs("2026-05-12T11:00:00Z"))

        // All-day omitted DTEND computes start + 1 day in fallbackZone
        val allDay1 = byUid.getValue("all-day-omitted-end")
        assertThat(allDay1.isAllDay).isTrue()
        assertThat(allDay1.startUtcMs).isEqualTo(
            LocalDateTime.of(2026, 5, 13, 0, 0).atZone(fallbackZone).toInstant().toEpochMilli(),
        )
        assertThat(allDay1.endUtcMs).isEqualTo(
            LocalDateTime.of(2026, 5, 14, 0, 0).atZone(fallbackZone).toInstant().toEpochMilli(),
        )

        // All-day 2-day span
        val allDay2 = byUid.getValue("all-day-bare-8-digit")
        assertThat(allDay2.isAllDay).isTrue()
        assertThat(allDay2.durationMs).isEqualTo(2L * 86_400_000L)
    }

    // -------------------------------------------------------------------------
    // RRULE Expansion, EXDATE, RECURRENCE-ID & Capping
    // -------------------------------------------------------------------------

    @Test
    fun parseIcs_expandsWeeklyByDayWithCountExdateAndRecurrenceIdOverride() {
        // 2026-05-06 is Wednesday. BYDAY=MO,WE,FR;COUNT=5 ->
        // #1 Wed May 6, #2 Fri May 8, #3 Mon May 11 (EXDATE), #4 Wed May 13 (overridden to 11:00), #5 Fri May 15
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            UID:series-calc
            RECURRENCE-ID:20260513T090000Z
            DTSTART:20260513T110000Z
            DTEND:20260513T123000Z
            SUMMARY:Calculus Lecture (Rescheduled)
            END:VEVENT
            BEGIN:VEVENT
            UID:series-calc
            DTSTART:20260506T090000Z
            DTEND:20260506T100000Z
            RRULE:FREQ=WEEKLY;INTERVAL=1;BYDAY=MO,WE,FR;COUNT=5
            EXDATE:20260511T090000Z
            SUMMARY:Calculus Lecture
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val events = IcsCalendarParser.parseIcs(
            icsText = ics,
            windowStartUtcMs = utcMs("2026-05-01T00:00:00Z"),
            windowEndUtcMs = utcMs("2026-05-31T23:59:59Z"),
            fallbackZoneId = utc,
        )

        assertThat(events).hasSize(4)
        assertThat(events.map { it.startUtcMs }).containsExactly(
            utcMs("2026-05-06T09:00:00Z"),
            utcMs("2026-05-08T09:00:00Z"),
            utcMs("2026-05-13T11:00:00Z"),
            utcMs("2026-05-15T09:00:00Z"),
        ).inOrder()
        assertThat(events[2].title).isEqualTo("Calculus Lecture (Rescheduled)")
        assertThat(events[2].durationMs).isEqualTo(90L * 60_000L)
    }

    @Test
    fun parseIcs_cancelledRecurrenceIdOverrideSuppressesMasterOccurrence() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            UID:daily-drill
            DTSTART:20260501T080000Z
            DTEND:20260501T083000Z
            RRULE:FREQ=DAILY;UNTIL=20260504T235959Z
            SUMMARY:Anki Drill
            END:VEVENT
            BEGIN:VEVENT
            UID:daily-drill
            RECURRENCE-ID:20260503T080000Z
            DTSTART:20260503T080000Z
            DTEND:20260503T083000Z
            STATUS:CANCELLED
            SUMMARY:Anki Drill
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val events = IcsCalendarParser.parseIcs(
            icsText = ics,
            windowStartUtcMs = utcMs("2026-05-01T00:00:00Z"),
            windowEndUtcMs = utcMs("2026-05-10T00:00:00Z"),
            fallbackZoneId = utc,
        )

        assertThat(events.map { it.startUtcMs }).containsExactly(
            utcMs("2026-05-01T08:00:00Z"),
            utcMs("2026-05-02T08:00:00Z"),
            utcMs("2026-05-04T08:00:00Z"),
        ).inOrder()
    }

    @Test
    fun parseIcs_fastForwardsOldUnboundedRRuleAndCapsAtMaxOccurrencesPerEvent() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            UID:legacy-daily
            DTSTART:20200101T100000Z
            DTEND:20200101T110000Z
            RRULE:FREQ=DAILY
            SUMMARY:Daily Reading
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        // 2-year window = ~730 days, must cap cleanly at MAX_EXPANDED_OCCURRENCES_PER_EVENT (400)
        val events = IcsCalendarParser.parseIcs(
            icsText = ics,
            windowStartUtcMs = utcMs("2026-01-01T00:00:00Z"),
            windowEndUtcMs = utcMs("2027-12-31T23:59:59Z"),
            fallbackZoneId = utc,
        )

        assertThat(events).hasSize(IcsCalendarParser.MAX_EXPANDED_OCCURRENCES_PER_EVENT)
        assertThat(events.first().startUtcMs).isEqualTo(utcMs("2026-01-01T10:00:00Z"))
    }

    @Test
    fun parseIcs_expandsMonthlyOrdinalByDayRule() {
        // First Monday of May (May 4), June (Jun 1), July (Jul 6) 2026
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            UID:monthly-review
            DTSTART:20260504T150000Z
            DTEND:20260504T160000Z
            RRULE:FREQ=MONTHLY;BYDAY=1MO;COUNT=3
            SUMMARY:Monthly Review
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val events = IcsCalendarParser.parseIcs(
            icsText = ics,
            windowStartUtcMs = utcMs("2026-05-01T00:00:00Z"),
            windowEndUtcMs = utcMs("2026-08-01T00:00:00Z"),
            fallbackZoneId = utc,
        )

        assertThat(events.map { it.startUtcMs }).containsExactly(
            utcMs("2026-05-04T15:00:00Z"),
            utcMs("2026-06-01T15:00:00Z"),
            utcMs("2026-07-06T15:00:00Z"),
        ).inOrder()
    }
}
