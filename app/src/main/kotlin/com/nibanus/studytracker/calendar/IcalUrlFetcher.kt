package com.nibanus.studytracker.calendar

import com.nibanus.studytracker.core.model.calendar.IcsCalendarParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Abstraction over HTTPS iCal feed fetching so `CalendarImportViewModel` remains 100% pure-JVM
 * testable with zero real sockets.
 */
interface CalendarUrlSource {
    suspend fun fetch(rawUrl: String): Result<ByteArray>
}

/**
 * Streams [inputStream] into memory while strictly enforcing [maxBytes] (default 15 MB).
 * Aborts immediately on overflow before allocating unbounded memory, and always closes the stream.
 */
internal fun readStreamBounded(
    inputStream: InputStream,
    maxBytes: Int = IcsCalendarParser.MAX_ICAL_BYTES,
): Result<ByteArray> = try {
    inputStream.use { stream ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8_192)
        var totalRead = 0
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            if (totalRead + read > maxBytes) {
                return Result.failure(
                    IllegalArgumentException(
                        "Calendar payload exceeds the ${maxBytes / (1024 * 1024)} MB safety limit.",
                    ),
                )
            }
            out.write(buffer, 0, read)
            totalRead += read
        }
        val bytes = out.toByteArray()
        if (bytes.isEmpty()) {
            Result.failure(IllegalArgumentException("Calendar content is empty."))
        } else {
            Result.success(bytes)
        }
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(
        IOException(
            e.message?.takeIf { it.isNotBlank() } ?: "Could not read calendar stream.",
            e,
        ),
    )
}

/**
 * Strict HTTPS-only iCal feed downloader with bounded redirect re-validation (blocking HTTPS->HTTP
 * downgrade and SSRF private-network redirects) and a hard 15 MB download ceiling.
 */
@Singleton
class HttpsIcalUrlFetcher @Inject constructor() : CalendarUrlSource {

    override suspend fun fetch(rawUrl: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        var currentUrl = IcsCalendarParser.validateAndNormalizeIcalUrl(rawUrl).getOrElse { error ->
            return@withContext Result.failure(error)
        }

        var redirectCount = 0
        try {
            while (redirectCount <= MAX_REDIRECTS) {
                val connection = (URL(currentUrl).openConnection() as? HttpsURLConnection)
                    ?: return@withContext Result.failure(
                        IllegalArgumentException("Only secure HTTPS calendar links are supported."),
                    )

                try {
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = CONNECT_TIMEOUT_MS
                    connection.readTimeout = READ_TIMEOUT_MS
                    connection.requestMethod = "GET"
                    connection.setRequestProperty(
                        "Accept",
                        "text/calendar, application/zip;q=0.9, */*;q=0.5",
                    )
                    connection.setRequestProperty("User-Agent", USER_AGENT)
                    connection.connect()

                    val statusCode = connection.responseCode
                    if (statusCode in REDIRECT_STATUS_CODES) {
                        if (redirectCount >= MAX_REDIRECTS) {
                            return@withContext Result.failure(
                                IOException("Too many redirects while fetching calendar link."),
                            )
                        }
                        val location = connection.getHeaderField("Location")?.trim()
                        if (location.isNullOrEmpty()) {
                            return@withContext Result.failure(
                                IOException("Calendar server returned an incomplete redirect."),
                            )
                        }
                        val resolvedTarget = runCatching {
                            URI(currentUrl).resolve(location).toString()
                        }.getOrElse {
                            return@withContext Result.failure(
                                IllegalArgumentException("Calendar redirect URL is invalid.", it),
                            )
                        }
                        currentUrl = IcsCalendarParser.validateAndNormalizeIcalUrl(resolvedTarget)
                            .getOrElse { validationError ->
                                return@withContext Result.failure(
                                    SecurityException(
                                        "Blocked unsafe calendar redirect: ${validationError.message}",
                                        validationError,
                                    ),
                                )
                            }
                        redirectCount += 1
                        continue
                    }

                    if (statusCode !in 200..299) {
                        return@withContext Result.failure(IOException(formatHttpErrorMessage(statusCode)))
                    }

                    val declaredLength = connection.contentLengthLong
                    if (declaredLength > IcsCalendarParser.MAX_ICAL_BYTES) {
                        return@withContext Result.failure(
                            IllegalArgumentException(
                                "Calendar feed exceeds the ${IcsCalendarParser.MAX_ICAL_BYTES / (1024 * 1024)} MB safety limit.",
                            ),
                        )
                    }

                    return@withContext readStreamBounded(
                        inputStream = connection.inputStream,
                        maxBytes = IcsCalendarParser.MAX_ICAL_BYTES,
                    )
                } finally {
                    connection.disconnect()
                }
            }
            Result.failure(IOException("Too many redirects while fetching calendar link."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnknownHostException) {
            Result.failure(
                IOException("Could not reach the calendar server. Check your connection and link.", e),
            )
        } catch (e: SocketTimeoutException) {
            Result.failure(
                IOException("Calendar download timed out. Please try again.", e),
            )
        } catch (e: SSLException) {
            Result.failure(
                IOException("Secure HTTPS handshake failed for this calendar link.", e),
            )
        } catch (e: IOException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(
                IOException(
                    e.message?.takeIf { it.isNotBlank() } ?: "Failed to fetch calendar link.",
                    e,
                ),
            )
        }
    }

    private fun formatHttpErrorMessage(statusCode: Int): String = when (statusCode) {
        401, 403 -> "Calendar link denied access (HTTP $statusCode). Use Google Calendar's Secret address in iCal format."
        404 -> "Calendar link was not found (HTTP 404). Double-check the URL."
        in 500..599 -> "Calendar server is temporarily unavailable (HTTP $statusCode). Try again shortly."
        else -> "Could not download calendar feed (HTTP $statusCode)."
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS: Int = 15_000
        private const val READ_TIMEOUT_MS: Int = 15_000
        private const val MAX_REDIRECTS: Int = 3
        private const val USER_AGENT: String = "YAST-Android/1.0"
        private val REDIRECT_STATUS_CODES: Set<Int> = setOf(301, 302, 303, 307, 308)
    }
}
