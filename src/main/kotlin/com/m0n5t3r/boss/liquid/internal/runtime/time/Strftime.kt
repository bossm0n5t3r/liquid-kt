package com.m0n5t3r.boss.liquid.internal.runtime.time

import java.time.format.TextStyle
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.abs

/** Ruby raises `ArgumentError` for a format that ends inside a directive's flags or width. */
internal class InvalidFormatException(format: String) : RuntimeException("invalid format: $format")

private enum class Padding {
    DEFAULT,
    NONE,
    SPACE,
    ZERO,
}

private class Directive(
    val padding: Padding,
    val upper: Boolean,
    val swapCase: Boolean,
    val width: Int?,
    val colons: Int,
)

private val COMPOSITES =
    mapOf(
        'c' to "%a %b %e %H:%M:%S %Y",
        'D' to "%m/%d/%y",
        'x' to "%m/%d/%y",
        'F' to "%Y-%m-%d",
        'R' to "%H:%M",
        'r' to "%I:%M:%S %p",
        'T' to "%H:%M:%S",
        'X' to "%H:%M:%S",
        'v' to "%e-%^b-%4Y",
    )

// The conversions Ruby accepts after the E and O modifiers, which it otherwise ignores.
private const val E_CONVERSIONS = "cCxXyY"
private const val O_CONVERSIONS = "deHkIlmMSuUVwWy"

/** Ruby's `Time#strftime`. Unknown directives are copied as written. */
internal fun strftime(time: RubyTime, format: String): String = buildString {
    var index = 0
    while (index < format.length) {
        val c = format[index]
        if (c != '%') {
            append(c)
            index++
            continue
        }
        val start = index
        index++
        var padding = Padding.DEFAULT
        var upper = false
        var swapCase = false
        while (index < format.length && format[index] in "-_0^#") {
            when (format[index]) {
                '-' -> padding = Padding.NONE
                '_' -> padding = Padding.SPACE
                '0' -> padding = Padding.ZERO
                '^' -> upper = true
                '#' -> swapCase = true
            }
            index++
        }
        val widthStart = index
        while (index < format.length && format[index] in '0'..'9') index++
        val width =
            if (index > widthStart) format.substring(widthStart, index).toIntOrNull() else null
        if (index >= format.length) throw InvalidFormatException(format)
        var colons = 0
        while (index < format.length && format[index] == ':') {
            colons++
            index++
        }
        var modifier: Char? = null
        if (colons == 0 && index < format.length && format[index] in "EO") {
            modifier = format[index]
            index++
        }
        if (index >= format.length) {
            append(format, start, format.length)
            break
        }
        val conversion = format[index]
        index++
        val directive = Directive(padding, upper, swapCase, width, colons)
        val accepted =
            when {
                colons > 0 -> conversion == 'z' && colons <= 3
                modifier == 'E' -> conversion in E_CONVERSIONS
                modifier == 'O' -> conversion in O_CONVERSIONS
                else -> true
            }
        val formatted = if (accepted) convert(time, conversion, directive) else null
        append(formatted ?: format.substring(start, index))
    }
}

private fun convert(time: RubyTime, conversion: Char, directive: Directive): String? {
    val dateTime = time.dateTime
    return when (conversion) {
        'Y' -> year(dateTime.year.toLong(), directive)
        'G' -> year(dateTime.get(IsoFields.WEEK_BASED_YEAR).toLong(), directive)
        'C' -> number(Math.floorDiv(dateTime.year, 100).toLong(), 2, directive)
        'y' -> number(Math.floorMod(dateTime.year, 100).toLong(), 2, directive)
        'g' ->
            number(
                Math.floorMod(dateTime.get(IsoFields.WEEK_BASED_YEAR), 100).toLong(),
                2,
                directive,
            )
        'm' -> number(dateTime.monthValue.toLong(), 2, directive)
        'd' -> number(dateTime.dayOfMonth.toLong(), 2, directive)
        'e' -> number(dateTime.dayOfMonth.toLong(), 2, directive, space = true)
        'j' -> number(dateTime.dayOfYear.toLong(), 3, directive)
        'H' -> number(dateTime.hour.toLong(), 2, directive)
        'k' -> number(dateTime.hour.toLong(), 2, directive, space = true)
        'I' -> number(hour12(dateTime.hour).toLong(), 2, directive)
        'l' -> number(hour12(dateTime.hour).toLong(), 2, directive, space = true)
        'M' -> number(dateTime.minute.toLong(), 2, directive)
        'S' -> number(dateTime.second.toLong(), 2, directive)
        'L' -> fraction(dateTime.nano, directive.width ?: 3)
        'N' -> fraction(dateTime.nano, directive.width ?: NANOSECOND_DIGITS)
        'u' -> number(dateTime.dayOfWeek.value.toLong(), 1, directive)
        'w' -> number((dateTime.dayOfWeek.value % 7).toLong(), 1, directive)
        'U' ->
            number(
                ((dateTime.dayOfYear + 6 - dateTime.dayOfWeek.value % 7) / 7).toLong(),
                2,
                directive,
            )
        'W' ->
            number(
                ((dateTime.dayOfYear + 6 - (dateTime.dayOfWeek.value + 6) % 7) / 7).toLong(),
                2,
                directive,
            )
        'V' -> number(dateTime.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR).toLong(), 2, directive)
        's' -> number(dateTime.toEpochSecond(), 1, directive)
        'A' -> name(dateTime.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US), directive)
        'a' -> name(dateTime.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US), directive)
        'B' -> name(dateTime.month.getDisplayName(TextStyle.FULL, Locale.US), directive)
        'b',
        'h' -> name(dateTime.month.getDisplayName(TextStyle.SHORT, Locale.US), directive)
        'p' -> meridian(dateTime.hour, directive, lower = directive.swapCase && !directive.upper)
        'P' -> meridian(dateTime.hour, directive, lower = !directive.upper && !directive.swapCase)
        'Z' ->
            when {
                time.zoneName.isEmpty() -> ""
                directive.swapCase -> pad(time.zoneName.lowercase(), directive)
                else -> name(time.zoneName, directive)
            }
        'z' -> offset(dateTime.offset.totalSeconds, directive)
        'n' -> pad("\n", directive)
        't' -> pad("\t", directive)
        '%' -> pad("%", directive)
        else ->
            COMPOSITES[conversion]?.let {
                val text = strftime(time, it)
                pad(if (directive.upper) text.uppercase() else text, directive)
            }
    }
}

private fun hour12(hour: Int): Int = if (hour % 12 == 0) 12 else hour % 12

/** `%Y` pads to four digits, plus the sign of a negative year. */
private fun year(value: Long, directive: Directive): String =
    number(value, if (value < 0) 5 else 4, directive)

private fun number(
    value: Long,
    defaultWidth: Int,
    directive: Directive,
    space: Boolean = false,
): String {
    val padChar =
        when (directive.padding) {
            Padding.NONE -> return value.toString()
            Padding.SPACE -> ' '
            Padding.ZERO -> '0'
            Padding.DEFAULT -> if (space) ' ' else '0'
        }
    val width = directive.width ?: defaultWidth
    if (value < 0 && padChar == '0') {
        return "-" + (-value).toString().padStart(width - 1, '0')
    }
    return value.toString().padStart(width, padChar)
}

private fun fraction(nanos: Int, digits: Int): String {
    val text = nanos.toString().padStart(NANOSECOND_DIGITS, '0')
    return if (digits <= NANOSECOND_DIGITS) text.substring(0, digits) else text.padEnd(digits, '0')
}

private fun name(value: String, directive: Directive): String =
    pad(if (directive.upper || directive.swapCase) value.uppercase() else value, directive)

private fun meridian(hour: Int, directive: Directive, lower: Boolean): String {
    val value = if (hour < 12) "AM" else "PM"
    return pad(if (lower) value.lowercase() else value, directive)
}

private fun pad(value: String, directive: Directive): String {
    val width = directive.width ?: return value
    return when (directive.padding) {
        Padding.NONE -> value
        Padding.ZERO -> value.padStart(width, '0')
        else -> value.padStart(width, ' ')
    }
}

/**
 * `%z` and its colon variants. The width pads the hours: with zeros after the sign, or with `_`
 * with spaces before it.
 */
private fun offset(totalSeconds: Int, directive: Directive): String {
    val sign = if (totalSeconds < 0) '-' else '+'
    val absolute = abs(totalSeconds)
    val hours = absolute / SECONDS_PER_HOUR
    val minutes = absolute % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val seconds = absolute % SECONDS_PER_MINUTE
    val minuteText = minutes.toString().padStart(2, '0')
    val secondText = seconds.toString().padStart(2, '0')
    val rest =
        when (directive.colons) {
            0 -> minuteText
            1 -> ":$minuteText"
            2 -> ":$minuteText:$secondText"
            else ->
                when {
                    seconds != 0 -> ":$minuteText:$secondText"
                    minutes != 0 -> ":$minuteText"
                    else -> ""
                }
        }
    val hourWidth = maxOf((directive.width ?: 0) - 1 - rest.length, 2)
    val hourText = hours.toString()
    return if (directive.padding == Padding.SPACE) {
        (sign + hourText).padStart(hourWidth + 1, ' ') + rest
    } else {
        sign + hourText.padStart(hourWidth, '0') + rest
    }
}
