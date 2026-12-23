package com.m0n5t3r.boss.liquid.internal.runtime.time

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

internal const val SECONDS_PER_MINUTE = 60
internal const val SECONDS_PER_HOUR = 60 * SECONDS_PER_MINUTE
internal const val NANOSECOND_DIGITS = 9

private val ZONE_ABBREVIATION = DateTimeFormatter.ofPattern("zzz", Locale.US)

/** A Ruby `Time`: an instant in a zone, with the zone name `%Z` prints. */
internal class RubyTime(val dateTime: ZonedDateTime, val zoneName: String) {
    companion object {
        /** A time in a real zone, named like Ruby names the local zone. */
        fun inZone(dateTime: ZonedDateTime): RubyTime = RubyTime(dateTime, zoneName(dateTime))

        /** A time at an offset no real zone matched; Ruby leaves its `%Z` empty. */
        fun atFixedOffset(dateTime: ZonedDateTime): RubyTime = RubyTime(dateTime, "")

        fun utc(dateTime: ZonedDateTime): RubyTime =
            RubyTime(dateTime.withZoneSameInstant(UTC), "UTC")

        /** Java date and time values play the role of Ruby objects that respond to `strftime`. */
        fun of(value: Any?, zone: ZoneId): RubyTime? =
            when (value) {
                is ZonedDateTime -> inZone(value)
                is OffsetDateTime -> inZone(value.toZonedDateTime())
                is LocalDateTime -> inZone(value.atZone(zone))
                is LocalDate -> inZone(value.atStartOfDay(zone))
                is Instant -> inZone(value.atZone(zone))
                is Date -> inZone(value.toInstant().atZone(zone))
                else -> null
            }
    }
}

internal val UTC: ZoneId = ZoneId.of("UTC")

internal fun zoneName(dateTime: ZonedDateTime): String =
    when (val zone = dateTime.zone) {
        is ZoneOffset -> if (zone.totalSeconds == 0) "UTC" else ""
        else -> ZONE_ABBREVIATION.format(dateTime)
    }
