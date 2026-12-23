package com.m0n5t3r.boss.liquid.internal.runtime.filter

import com.m0n5t3r.boss.liquid.LiquidRenderException
import com.m0n5t3r.boss.liquid.internal.runtime.time.InvalidFormatException
import com.m0n5t3r.boss.liquid.internal.runtime.time.RubyTime
import com.m0n5t3r.boss.liquid.internal.runtime.time.parseTime
import com.m0n5t3r.boss.liquid.internal.runtime.time.strftime
import java.math.BigInteger
import java.time.Clock
import java.time.DateTimeException
import java.time.Instant

private val UNIX_TIMESTAMP = Regex("""\A\d+\z""")

internal object DateFilters {
    /** Liquid's `date`: input that is not a date, or an empty format, passes through. */
    fun date(value: Any?, format: Any?, clock: Clock, line: Int): Any? {
        val pattern = liquidString(format, line)
        if (pattern.isEmpty()) return value
        val time = toDate(value, clock) ?: return value
        return try {
            strftime(time, pattern)
        } catch (e: InvalidFormatException) {
            throw LiquidRenderException(e.message ?: "invalid format: $pattern", line)
        }
    }

    /** Liquid's `Utils.to_date`. */
    private fun toDate(value: Any?, clock: Clock): RubyTime? {
        RubyTime.of(value, clock.zone)?.let {
            return it
        }
        return when (value) {
            is Byte,
            is Short,
            is Int,
            is Long,
            is BigInteger -> fromEpochSeconds(value.toString(), clock)
            is String -> {
                if (value.isEmpty()) return null
                val text = value.lowercase()
                when {
                    text == "now" || text == "today" ->
                        RubyTime.inZone(clock.instant().atZone(clock.zone))
                    UNIX_TIMESTAMP.matches(text) -> fromEpochSeconds(text, clock)
                    else -> parseTime(text, clock)
                }
            }
            else -> null
        }
    }

    private fun fromEpochSeconds(seconds: String, clock: Clock): RubyTime? =
        try {
            RubyTime.inZone(Instant.ofEpochSecond(seconds.toLong()).atZone(clock.zone))
        } catch (_: NumberFormatException) {
            null
        } catch (_: DateTimeException) {
            null
        }
}
