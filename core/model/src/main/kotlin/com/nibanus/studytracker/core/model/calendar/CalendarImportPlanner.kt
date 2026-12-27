package com.nibanus.studytracker.core.model.calendar

import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Todo
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/**
 * Pure deterministic classifier, subject matcher, and deduplicator converting
 * [ParsedCalendarEvent] instances into reviewable [CalendarImportCandidate] rows.
 */
object CalendarImportPlanner {

    const val GCAL_UID_TAG_PREFIX: String = "[gcal:"

    private const val MIN_SESSION_DURATION_MS: Long = 60_000L
    private const val MAX_SESSION_DURATION_MS: Long = 16L * 3_600_000L
    private const val DUPLICATE_TIME_TOLERANCE_MS: Long = 120_000L
    private const val MAX_LOCATION_SNIPPET_CHARS: Int = 60
    private const val MAX_DESCRIPTION_SNIPPET_CHARS: Int = 120
    private const val MAX_NOTE_PREFIX_CHARS: Int = 220

    private val MILESTONE_KEYWORD_REGEX = Regex(
        "(?<![\\p{L}])(?:exams?|finals?|midterms?|tests?|quiz(?:zes)?|ielts|toefl|sat|jlpt|deadlines?|defense|thi|kiểm\\s+tra|hạn\\s+nộp)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    )

    private val WHITESPACE_RUN_REGEX = Regex("\\s+")

    /**
     * Deterministic marker embedded inside imported session notes (`[gcal:<12-hex>]`) so
     * re-imports still detect duplicates even if the user later edits the session start/end time.
     */
    fun uidMarkerFor(event: ParsedCalendarEvent): String {
        val digest = shortSha256Hex("${event.uid.trim()}|${event.startUtcMs}", 12)
        return "$GCAL_UID_TAG_PREFIX$digest]"
    }

    /**
     * Builds a compact, human-readable note combining the event title, optional trimmed location
     * and description snippet, and the deterministic `[gcal:<shortHash>]` deduplication tag.
     */
    fun formatImportedSessionNote(event: ParsedCalendarEvent): String {
        val title = collapseWhitespace(event.title).ifEmpty { "Imported calendar event" }
        val location = event.location?.let(::collapseWhitespace)?.takeIf { it.isNotEmpty() }
            ?.truncateWithEllipsis(MAX_LOCATION_SNIPPET_CHARS)
        val description = event.description?.let(::collapseWhitespace)?.takeIf {
            it.isNotEmpty() && !it.equals(title, ignoreCase = true)
        }?.truncateWithEllipsis(MAX_DESCRIPTION_SNIPPET_CHARS)

        val parts = ArrayList<String>(3)
        parts.add(title)
        if (location != null) parts.add("@ $location")
        if (description != null) parts.add(description)

        val prefix = parts.joinToString(" · ").truncateWithEllipsis(MAX_NOTE_PREFIX_CHARS)
        val tag = uidMarkerFor(event)
        return "$prefix $tag"
    }

    /**
     * Suggests the best [CalendarImportTarget] for [event] relative to [nowUtcMs]:
     * - Past timed event (`1 min .. 16 h`, ended at or before [nowUtcMs]) -> [CalendarImportTarget.STUDY_SESSION]
     * - Upcoming event matching exam/milestone keywords -> [CalendarImportTarget.D_DAY_GOAL]
     * - Upcoming general event -> [CalendarImportTarget.TODO]
     * - Otherwise (past all-day, >16 h block, etc.) -> [CalendarImportTarget.TODO]
     */
    fun suggestTarget(
        event: ParsedCalendarEvent,
        nowUtcMs: Long,
    ): CalendarImportTarget {
        if (!event.isAllDay &&
            event.endUtcMs <= nowUtcMs &&
            event.durationMs in MIN_SESSION_DURATION_MS..MAX_SESSION_DURATION_MS
        ) {
            return CalendarImportTarget.STUDY_SESSION
        }

        val isUpcoming = event.startUtcMs > nowUtcMs || (event.isAllDay && event.endUtcMs > nowUtcMs)
        if (isUpcoming) {
            val normalizedTitle = Normalizer.normalize(event.title, Normalizer.Form.NFC)
            if (MILESTONE_KEYWORD_REGEX.containsMatchIn(normalizedTitle)) {
                return CalendarImportTarget.D_DAY_GOAL
            }
            return CalendarImportTarget.TODO
        }

        return CalendarImportTarget.TODO
    }

    /**
     * Matches active non-deleted [subjects] case-insensitively against [ParsedCalendarEvent.title]
     * first, then [ParsedCalendarEvent.calendarName], preferring the longest subject name match.
     * Falls back to [defaultSubjectId] if it refers to an active subject, otherwise the first
     * active subject (or `null` when none exist).
     */
    fun matchSubjectId(
        event: ParsedCalendarEvent,
        subjects: List<Subject>,
        defaultSubjectId: String?,
    ): String? {
        val activeSubjects = subjects.filter { !it.isArchived && it.deletedAtMs == null }
        if (activeSubjects.isEmpty()) return null

        val matchable = activeSubjects
            .mapNotNull { subject ->
                val cleanName = Normalizer.normalize(subject.name.trim(), Normalizer.Form.NFC)
                    .lowercase(Locale.ROOT)
                if (cleanName.isEmpty()) null else subject to cleanName
            }
            .sortedWith(
                compareByDescending<Pair<Subject, String>> { it.second.length }
                    .thenBy { it.first.sortOrder }
                    .thenBy { it.first.id },
            )

        val normalizedTitle = Normalizer.normalize(event.title, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        matchable.firstOrNull { (_, name) -> normalizedTitle.contains(name) }?.let { (subject, _) ->
            return subject.id
        }

        val normalizedCalendar = event.calendarName
            ?.let { Normalizer.normalize(it, Normalizer.Form.NFC).lowercase(Locale.ROOT) }
        if (!normalizedCalendar.isNullOrBlank()) {
            matchable.firstOrNull { (_, name) -> normalizedCalendar.contains(name) }?.let { (subject, _) ->
                return subject.id
            }
        }

        if (defaultSubjectId != null && activeSubjects.any { it.id == defaultSubjectId }) {
            return defaultSubjectId
        }
        return activeSubjects.first().id
    }

    /**
     * Resolves the logical [StudyDayKey] for [event]. All-day events stay anchored to their exact
     * calendar date in [zoneId] regardless of [dayResetMinutes], whereas timed events follow
     * [StudyDayKey.fromInstant].
     */
    fun resolveEventDayKey(
        event: ParsedCalendarEvent,
        zoneId: ZoneId,
        dayResetMinutes: Int,
    ): StudyDayKey = if (event.isAllDay) {
        StudyDayKey.fromLocalDate(
            Instant.ofEpochMilli(event.startUtcMs).atZone(zoneId).toLocalDate(),
        )
    } else {
        StudyDayKey.fromInstant(event.startUtcMs, zoneId, dayResetMinutes)
    }

    /**
     * Checks whether importing [event] as [target] duplicates any existing non-deleted record.
     * Returns a human-readable duplicate reason string when a match is found, or `null` otherwise.
     */
    fun findDuplicateReason(
        event: ParsedCalendarEvent,
        target: CalendarImportTarget,
        existingSessions: List<StudySession>,
        existingTodos: List<Todo>,
        existingDDays: List<DDayGoal>,
        dayResetMinutes: Int,
        zoneId: ZoneId,
    ): String? {
        val activeSessions = existingSessions.filter { it.deletedAtMs == null }
        val activeTodos = existingTodos.filter { it.deletedAtUtcMs == null }
        val activeDDays = existingDDays.filter { it.deletedAtUtcMs == null }
        return checkDuplicateIndexed(
            event = event,
            target = target,
            activeSessions = activeSessions,
            nonRecurringTodoKeys = buildNonRecurringTodoKeySet(activeTodos),
            recurringTodos = activeTodos.filter { it.isRecurring },
            dDayKeys = buildDDayKeySet(activeDDays),
            dayResetMinutes = dayResetMinutes,
            zoneId = zoneId,
        )
    }

    /**
     * Classifies, matches subjects, deduplicates, and computes default selection flags for every
     * parsed calendar event.
     */
    fun buildCandidates(
        events: List<ParsedCalendarEvent>,
        subjects: List<Subject>,
        existingSessions: List<StudySession>,
        existingTodos: List<Todo>,
        existingDDays: List<DDayGoal>,
        nowUtcMs: Long,
        dayResetMinutes: Int,
        zoneId: ZoneId,
        defaultSubjectId: String? = null,
    ): List<CalendarImportCandidate> {
        if (events.isEmpty()) return emptyList()

        val activeSessions = existingSessions.filter { it.deletedAtMs == null }
        val activeTodos = existingTodos.filter { it.deletedAtUtcMs == null }
        val activeDDays = existingDDays.filter { it.deletedAtUtcMs == null }

        val nonRecurringTodoKeys = buildNonRecurringTodoKeySet(activeTodos)
        val recurringTodos = activeTodos.filter { it.isRecurring }
        val dDayKeys = buildDDayKeySet(activeDDays)

        val usedKeys = HashMap<String, Int>(events.size)

        return events.map { event ->
            val target = suggestTarget(event, nowUtcMs)
            val matchedSubjectId = matchSubjectId(event, subjects, defaultSubjectId)
            val duplicateReason = checkDuplicateIndexed(
                event = event,
                target = target,
                activeSessions = activeSessions,
                nonRecurringTodoKeys = nonRecurringTodoKeys,
                recurringTodos = recurringTodos,
                dDayKeys = dDayKeys,
                dayResetMinutes = dayResetMinutes,
                zoneId = zoneId,
            )
            val isDuplicate = duplicateReason != null
            val isPastNonSessionFallback =
                !isDuplicate && target == CalendarImportTarget.TODO && event.endUtcMs <= nowUtcMs
            val isSelected = !isDuplicate && !isPastNonSessionFallback

            val baseKey = shortSha256Hex(
                "${event.uid}|${event.startUtcMs}|${event.endUtcMs}|${event.title}",
                16,
            )
            val seenCount = usedKeys.getOrDefault(baseKey, 0) + 1
            usedKeys[baseKey] = seenCount
            val uniqueKey = if (seenCount == 1) baseKey else "$baseKey#$seenCount"

            CalendarImportCandidate(
                key = uniqueKey,
                event = event,
                target = target,
                matchedSubjectId = matchedSubjectId,
                isSelected = isSelected,
                isDuplicate = isDuplicate,
                duplicateReason = duplicateReason,
            )
        }
    }

    private fun checkDuplicateIndexed(
        event: ParsedCalendarEvent,
        target: CalendarImportTarget,
        activeSessions: List<StudySession>,
        nonRecurringTodoKeys: Set<Pair<StudyDayKey?, String>>,
        recurringTodos: List<Todo>,
        dDayKeys: Set<Pair<StudyDayKey, String>>,
        dayResetMinutes: Int,
        zoneId: ZoneId,
    ): String? = when (target) {
        CalendarImportTarget.STUDY_SESSION -> {
            val uidMarker = uidMarkerFor(event)
            val byMarker = activeSessions.any { it.note?.contains(uidMarker) == true }
            if (byMarker) {
                "Already imported from calendar"
            } else {
                val byTime = activeSessions.any { session ->
                    abs(session.startUtcMs - event.startUtcMs) <= DUPLICATE_TIME_TOLERANCE_MS &&
                        abs(session.endUtcMs - event.endUtcMs) <= DUPLICATE_TIME_TOLERANCE_MS
                }
                if (byTime) "Matches existing study session time" else null
            }
        }

        CalendarImportTarget.TODO -> {
            val dayKey = resolveEventDayKey(event, zoneId, dayResetMinutes)
            val normalizedTitle = normalizeComparisonTitle(event.title)
            val matchesOneOff = (dayKey to normalizedTitle) in nonRecurringTodoKeys
            val matchesRecurring = !matchesOneOff && recurringTodos.any { todo ->
                todo.isScheduledForDay(dayKey) && normalizeComparisonTitle(todo.title) == normalizedTitle
            }
            if (matchesOneOff || matchesRecurring) {
                "Matching task already exists on this day"
            } else {
                null
            }
        }

        CalendarImportTarget.D_DAY_GOAL -> {
            val dayKey = resolveEventDayKey(event, zoneId, dayResetMinutes)
            val normalizedTitle = normalizeComparisonTitle(event.title)
            if ((dayKey to normalizedTitle) in dDayKeys) {
                "Matching D-Day goal already exists"
            } else {
                null
            }
        }
    }

    private fun buildNonRecurringTodoKeySet(activeTodos: List<Todo>): Set<Pair<StudyDayKey?, String>> =
        activeTodos
            .asSequence()
            .filter { !it.isRecurring }
            .map { it.targetDayKey to normalizeComparisonTitle(it.title) }
            .toHashSet()

    private fun buildDDayKeySet(activeDDays: List<DDayGoal>): Set<Pair<StudyDayKey, String>> =
        activeDDays
            .asSequence()
            .map { it.targetDayKey to normalizeComparisonTitle(it.title) }
            .toHashSet()

    private fun normalizeComparisonTitle(title: String): String =
        Normalizer.normalize(title.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)

    private fun collapseWhitespace(text: String): String =
        text.trim().replace(WHITESPACE_RUN_REGEX, " ")

    private fun String.truncateWithEllipsis(maxLength: Int): String =
        if (length <= maxLength) this else take((maxLength - 1).coerceAtLeast(1)).trimEnd() + "…"

    private fun shortSha256Hex(input: String, hexChars: Int): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        val byteCount = ((hexChars + 1) / 2).coerceAtMost(digest.size)
        val sb = StringBuilder(byteCount * 2)
        for (i in 0 until byteCount) {
            val b = digest[i].toInt() and 0xFF
            sb.append(HEX_DIGITS[b ushr 4])
            sb.append(HEX_DIGITS[b and 0x0F])
        }
        return sb.substring(0, hexChars.coerceAtMost(sb.length))
    }

    private val HEX_DIGITS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f',
    )
}
