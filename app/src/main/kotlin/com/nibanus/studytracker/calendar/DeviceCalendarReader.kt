package com.nibanus.studytracker.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.nibanus.studytracker.core.model.calendar.DeviceCalendarAccount
import com.nibanus.studytracker.core.model.calendar.IcsCalendarParser
import com.nibanus.studytracker.core.model.calendar.ParsedCalendarEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Abstraction over Android's local Calendar Provider so `CalendarImportViewModel` remains
 * 100% pure-JVM testable without Android framework dependencies.
 */
interface CalendarDeviceSource {
    fun hasCalendarPermission(): Boolean

    suspend fun loadCalendars(): Result<List<DeviceCalendarAccount>>

    suspend fun loadEvents(
        calendarIds: Set<Long>,
        windowStartUtcMs: Long,
        windowEndUtcMs: Long,
    ): Result<List<ParsedCalendarEvent>>
}

/**
 * Reads calendars and expanded event instances (including recurring Google Calendar series)
 * from the device's Android [CalendarContract] strictly on [Dispatchers.IO].
 */
@Singleton
class AndroidDeviceCalendarReader @Inject constructor(
    @ApplicationContext private val context: Context,
) : CalendarDeviceSource {

    override fun hasCalendarPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED

    override suspend fun loadCalendars(): Result<List<DeviceCalendarAccount>> =
        withContext(Dispatchers.IO) {
            if (!hasCalendarPermission()) {
                return@withContext Result.failure(
                    SecurityException("Calendar read permission has not been granted."),
                )
            }

            try {
                val allRows = ArrayList<Pair<DeviceCalendarAccount, Boolean>>()
                context.contentResolver.query(
                    CalendarContract.Calendars.CONTENT_URI,
                    CALENDARS_PROJECTION,
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(CalendarContract.Calendars._ID)
                    val displayNameIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                    val accountNameIdx = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
                    val colorIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_COLOR)
                    val isPrimaryIdx = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)
                    val visibleIdx = cursor.getColumnIndex(CalendarContract.Calendars.VISIBLE)

                    while (cursor.moveToNext()) {
                        if (idIdx < 0 || cursor.isNull(idIdx)) continue
                        val id = cursor.getLong(idIdx)
                        val accountName = cursor.getSafeString(accountNameIdx)?.trim().orEmpty()
                        val rawDisplayName = cursor.getSafeString(displayNameIdx)?.trim().orEmpty()
                        val displayName = rawDisplayName.ifEmpty {
                            accountName.ifEmpty { "Calendar #$id" }
                        }
                        val colorArgb = if (colorIdx >= 0 && !cursor.isNull(colorIdx)) {
                            cursor.getInt(colorIdx)
                        } else {
                            DEFAULT_CALENDAR_COLOR_ARGB
                        }
                        val isPrimary = isPrimaryIdx >= 0 && !cursor.isNull(isPrimaryIdx) &&
                            cursor.getInt(isPrimaryIdx) != 0
                        val isVisible = visibleIdx < 0 || cursor.isNull(visibleIdx) ||
                            cursor.getInt(visibleIdx) != 0

                        allRows.add(
                            DeviceCalendarAccount(
                                id = id,
                                displayName = displayName,
                                accountName = accountName,
                                colorArgb = colorArgb,
                                isPrimary = isPrimary,
                            ) to isVisible,
                        )
                    }
                }

                val visibleOnly = allRows.filter { it.second }.map { it.first }
                val selected = if (visibleOnly.isNotEmpty()) visibleOnly else allRows.map { it.first }
                val sorted = selected.sortedWith(
                    compareByDescending<DeviceCalendarAccount> { it.isPrimary }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.displayName }
                        .thenBy { it.id },
                )
                Result.success(sorted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                Result.failure(SecurityException("Calendar access was denied by the system.", e))
            } catch (e: Exception) {
                Result.failure(
                    IllegalStateException(
                        e.message?.takeIf { it.isNotBlank() }
                            ?: "Unable to read calendars from this device.",
                        e,
                    ),
                )
            }
        }

    override suspend fun loadEvents(
        calendarIds: Set<Long>,
        windowStartUtcMs: Long,
        windowEndUtcMs: Long,
    ): Result<List<ParsedCalendarEvent>> = withContext(Dispatchers.IO) {
        if (calendarIds.isEmpty() || windowEndUtcMs < windowStartUtcMs) {
            return@withContext Result.success(emptyList())
        }
        if (!hasCalendarPermission()) {
            return@withContext Result.failure(
                SecurityException("Calendar read permission has not been granted."),
            )
        }

        try {
            // Pad query bounds by ±24h so UTC-stored all-day events near local timezone boundaries
            // (e.g. UTC+7 or UTC-8) are never dropped before local normalization.
            val paddedStart = (windowStartUtcMs - MILLIS_PER_DAY).coerceAtLeast(0L)
            val paddedEnd = windowEndUtcMs + MILLIS_PER_DAY
            val instancesUri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
                ContentUris.appendId(this, paddedStart)
                ContentUris.appendId(this, paddedEnd)
            }.build()

            val zoneId = ZoneId.systemDefault()
            val parsedEvents = ArrayList<ParsedCalendarEvent>()

            context.contentResolver.query(
                instancesUri,
                INSTANCES_PROJECTION,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                val eventIdIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                val calendarIdIdx = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_ID)
                val calendarNameIdx = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_DISPLAY_NAME)
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val descriptionIdx = cursor.getColumnIndex(CalendarContract.Instances.DESCRIPTION)
                val locationIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
                val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val statusIdx = cursor.getColumnIndex(CalendarContract.Instances.STATUS)

                while (cursor.moveToNext()) {
                    if (calendarIdIdx < 0 || cursor.isNull(calendarIdIdx)) continue
                    val calendarId = cursor.getLong(calendarIdIdx)
                    if (calendarId !in calendarIds) continue

                    if (statusIdx >= 0 && !cursor.isNull(statusIdx) &&
                        cursor.getInt(statusIdx) == CalendarContract.Events.STATUS_CANCELED
                    ) {
                        continue
                    }

                    if (eventIdIdx < 0 || cursor.isNull(eventIdIdx)) continue
                    if (beginIdx < 0 || cursor.isNull(beginIdx)) continue

                    val eventId = cursor.getLong(eventIdIdx)
                    val rawBegin = cursor.getLong(beginIdx)
                    val rawEnd = if (endIdx >= 0 && !cursor.isNull(endIdx)) {
                        cursor.getLong(endIdx)
                    } else {
                        rawBegin
                    }
                    val isAllDay = allDayIdx >= 0 && !cursor.isNull(allDayIdx) &&
                        cursor.getInt(allDayIdx) != 0

                    val (startUtcMs, endUtcMs) = if (isAllDay) {
                        normalizeAllDayBoundsToLocal(rawBegin, rawEnd, zoneId)
                    } else {
                        rawBegin to rawEnd.coerceAtLeast(rawBegin)
                    }

                    // Filter to the user's exact requested window after local all-day normalization.
                    val intersectsWindow = if (isAllDay) {
                        startUtcMs <= windowEndUtcMs && endUtcMs > windowStartUtcMs
                    } else {
                        startUtcMs <= windowEndUtcMs && endUtcMs >= windowStartUtcMs
                    }
                    if (!intersectsWindow) continue

                    val title = cursor.getSafeString(titleIdx)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: UNTITLED_EVENT
                    val description = cursor.getSafeString(descriptionIdx)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                    val location = cursor.getSafeString(locationIdx)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                    val calendarName = cursor.getSafeString(calendarNameIdx)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }

                    parsedEvents.add(
                        ParsedCalendarEvent(
                            uid = "android-$calendarId-$eventId-$rawBegin",
                            title = title,
                            description = description,
                            location = location,
                            calendarName = calendarName,
                            startUtcMs = startUtcMs,
                            endUtcMs = endUtcMs,
                            isAllDay = isAllDay,
                        ),
                    )
                }
            }

            val bounded = parsedEvents
                .sortedWith(
                    compareBy<ParsedCalendarEvent> { it.startUtcMs }
                        .thenBy { it.endUtcMs }
                        .thenBy { it.uid },
                )
                .take(IcsCalendarParser.MAX_TOTAL_EVENTS)

            Result.success(bounded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Result.failure(SecurityException("Calendar access was denied by the system.", e))
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "Unable to load events from the device calendar.",
                    e,
                ),
            )
        }
    }

    private fun Cursor.getSafeString(columnIndex: Int): String? =
        if (columnIndex >= 0 && !isNull(columnIndex)) getString(columnIndex) else null

    companion object {
        private const val MILLIS_PER_DAY: Long = 86_400_000L
        private const val DEFAULT_CALENDAR_COLOR_ARGB: Int = 0xFF6BA3FF.toInt()
        private const val UNTITLED_EVENT: String = "(Untitled event)"

        private val CALENDARS_PROJECTION: Array<String> = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.VISIBLE,
        )

        private val INSTANCES_PROJECTION: Array<String> = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.STATUS,
        )

        /**
         * Android Calendar Provider stores all-day `BEGIN` / `END` as UTC midnight (`00:00 UTC`).
         * Converts those UTC calendar dates into local [zoneId] start-of-day timestamps matching
         * [IcsCalendarParser]'s all-day semantics so users in non-UTC timezones (e.g. UTC+7) never
         * see all-day exams or tasks shifted across dates.
         */
        internal fun normalizeAllDayBoundsToLocal(
            rawBeginUtcMs: Long,
            rawEndUtcMs: Long,
            zoneId: ZoneId,
        ): Pair<Long, Long> {
            val startDate = Instant.ofEpochMilli(rawBeginUtcMs).atZone(ZoneOffset.UTC).toLocalDate()
            val endDateCandidate = Instant.ofEpochMilli(rawEndUtcMs).atZone(ZoneOffset.UTC).toLocalDate()
            val endDate = if (endDateCandidate.isAfter(startDate)) {
                endDateCandidate
            } else {
                startDate.plusDays(1)
            }
            val startLocalMs = startDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val endLocalMs = endDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
            return startLocalMs to endLocalMs.coerceAtLeast(startLocalMs)
        }
    }
}
