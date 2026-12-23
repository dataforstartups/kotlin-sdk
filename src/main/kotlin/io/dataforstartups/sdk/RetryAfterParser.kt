package io.dataforstartups.sdk

import java.time.Clock
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.math.ceil

internal object RetryAfterParser {
    /**
     * Parses an HTTP `Retry-After` header value as either delta-seconds or an RFC 1123 HTTP-date.
     * Returns `null` if the header is missing or unparseable.
     */
    fun parse(headerValue: String?, clock: Clock): Duration? {
        val raw = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null

        // Delta-seconds (integer or decimal)
        raw.toLongOrNull()?.let { seconds ->
            return Duration.ofSeconds(seconds.coerceAtLeast(0L))
        }
        raw.toDoubleOrNull()?.let { seconds ->
            if (seconds.isFinite()) {
                val clampedMillis = ceil(seconds.coerceAtLeast(0.0) * 1000.0).toLong()
                return Duration.ofMillis(clampedMillis)
            }
        }

        // HTTP-date (RFC 1123)
        return try {
            val target = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()
            val delta = Duration.between(clock.instant(), target)
            if (delta.isNegative) Duration.ZERO else delta
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun toCeilingSeconds(duration: Duration?): Long? {
        if (duration == null) return null
        if (duration.isZero || duration.isNegative) return 0L
        return if (duration.nano > 0) duration.seconds + 1L else duration.seconds
    }
}
