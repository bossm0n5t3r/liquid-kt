package com.m0n5t3r.boss.liquid.internal.runtime.time

import java.time.Clock
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

private const val MONTHS = "jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec"
private const val ERA = """c(?:e|\.e\.)|b(?:ce|\.c\.e\.)|a(?:d|\.d\.)|b(?:c|\.c\.)"""
private val MONTH_NAMES = MONTHS.split('|')

private fun pattern(source: String) = Regex(source, RegexOption.IGNORE_CASE)

// Date._parse treats anything outside this set as a separator.
private val SEPARATORS = Regex("""[^-+',./:@\p{IsAlphabetic}\d\[\]]+""")
private val DAY = pattern("""\b(sun|mon|tue|wed|thu|fri|sat)[^-/\d\s]*""")
private val TIME =
    pattern(
        """(\d+\s*(?:(?::\s*\d+(?:\s*:\s*\d+(?:[,.]\d*)?)?|h(?:\s*\d+m?(?:\s*\d+s?)?)?)""" +
            """(?:\s*[ap](?:m\b|\.m\.))?|[ap](?:m\b|\.m\.)))""" +
            """(?:\s*((?:gmt|utc?)?[-+]\d+(?:[,.:]\d+(?::\d+)?)?""" +
            """|(?-i:[\p{IsAlphabetic}.\s]+)(?:standard|daylight)\stime\b""" +
            """|(?-i:\p{IsAlphabetic}+)(?:\sdst)?\b))?"""
    )
private val TIME_FIELDS =
    pattern(
        """\A(\d+)h?(?:\s*:?\s*(\d+)m?(?:\s*:?\s*(\d+)(?:[,.](\d+))?s?)?)?(?:\s*([ap])(?:m\b|\.m\.))?"""
    )
private val EU =
    pattern(
        """'?\b(\d+)[^-\d\s]*\s*($MONTHS)[^-\d\s']*(?:\s*($ERA)?\s*('?-?\d+(?:(?:st|nd|rd|th)\b)?))?"""
    )
private val US =
    pattern("""\b($MONTHS)[^-\d\s']*\s*('?\d+)[^-\d\s']*(?:\s*,?\s*($ERA)?\s*('?-?\d+))?""")
private val ISO = pattern("""('?[-+]?\d+)-(\d+)-('?-?\d+)""")
private val VMS_DAY_FIRST = pattern("""('?-?\d+)-($MONTHS)[^-/.]*-('?-?\d+)""")
private val VMS_MONTH_FIRST = pattern("""\b($MONTHS)[^-/.]*-('?-?\d+)(?:-('?-?\d+))?""")
private val SLASH = pattern("""('?-?\d+)/\s*('?\d+)(?:\D\s*('?-?\d+))?""")
private val DOT = pattern("""('?-?\d+)\.\s*('?\d+)\.\s*('?-?\d+)""")
private val ISO_WEEK = pattern("""\b(\d{2}|\d{4})?-?w(\d{2})(?:-?(\d))?\b""")
private val ISO_WEEKDAY = pattern("""-w-(\d)\b""")
private val ISO_MONTH_DAY = pattern("""--(\d{2})?-(\d{2})\b""")
private val ISO_MONTH = pattern("""--(\d{2})(\d{2})?\b""")
private val ISO_ORDINAL_GUARD = pattern("""[,.](\d{2}|\d{4})-\d{3}\b""")
private val ISO_ORDINAL = pattern("""\b(\d{2}|\d{4})-(\d{3})\b""")
private val ISO_YEAR_DAY_GUARD = pattern("""\d-\d{3}\b""")
private val ISO_YEAR_DAY = pattern("""\b-(\d{3})\b""")
private val YEAR = pattern("""'(\d+)\b""")
private val MONTH = pattern("""\b($MONTHS)\S*""")
private val MONTH_DAY = pattern("""(\d+)(st|nd|rd|th)\b""")
private val DIGITS =
    pattern(
        """([-+]?)(\d{2,14})(?:\s*t?\s*(\d{2,6})?(?:[,.](\d*))?)?""" +
            """(?:\s*(z\b|[-+]\d{1,4}\b|\[[-+]?\d[^\]]*\]))?"""
    )
private val BC = pattern("""\b(bc\b|bce\b|b\.c\.|b\.c\.e\.)""")
private val FRAGMENT = pattern("""\A\s*(\d{1,2})\s*\z""")

private val NUMERIC_OFFSET = Regex("""\A([+-])(\d\d)(:?)(\d\d)(?:\3(\d\d))?\z""")
private val HOUR_OFFSET = Regex("""\A[+-]\d\d\z""")
private val UTC_ZONE = Regex("""\A(?:-00:00|-0000|-00|UTC|Z|UT)\z""", RegexOption.IGNORE_CASE)

// Ruby's Time::ZoneOffset, in hours.
private val ZONE_OFFSETS =
    mapOf(
        "UTC" to 0,
        "Z" to 0,
        "UT" to 0,
        "GMT" to 0,
        "EST" to -5,
        "EDT" to -4,
        "CST" to -6,
        "CDT" to -5,
        "MST" to -7,
        "MDT" to -6,
        "PST" to -8,
        "PDT" to -7,
        "A" to 1,
        "B" to 2,
        "C" to 3,
        "D" to 4,
        "E" to 5,
        "F" to 6,
        "G" to 7,
        "H" to 8,
        "I" to 9,
        "K" to 10,
        "L" to 11,
        "M" to 12,
        "N" to -1,
        "O" to -2,
        "P" to -3,
        "Q" to -4,
        "R" to -5,
        "S" to -6,
        "T" to -7,
        "U" to -8,
        "V" to -9,
        "W" to -10,
        "X" to -11,
        "Y" to -12,
    )

/** The fields `Date._parse` finds, before `Time.parse` fills the rest from the current time. */
private class DateFields {
    var year: Long? = null
    var yearDay: Int? = null
    var month: Int? = null
    var day: Int? = null
    var hour: Int? = null
    var minute: Int? = null
    var second: Int? = null
    var nanos: Int? = null
    var zone: String? = null
    var century = true
    var bc = false
}

/**
 * Ruby's `Time.parse(text, now)`: `Date._parse` finds date fields, and the fields before the first
 * one found come from `now`. Returns null where Ruby raises `ArgumentError`.
 */
internal fun parseTime(text: String, clock: Clock): RubyTime? =
    try {
        makeTime(parseDate(text), clock)
    } catch (_: DateTimeException) {
        null
    } catch (_: ArithmeticException) {
        null
    } catch (_: NumberFormatException) {
        null
    }

private fun parseDate(text: String): DateFields {
    val fields = DateFields()
    val source = StringBuilder(text.replace(SEPARATORS, " "))
    val alpha = source.any { it.isLetter() }
    val digit = source.any { it in '0'..'9' }
    val dash = '-' in source
    val dot = '.' in source
    val slash = '/' in source

    fun match(regex: Regex, apply: (MatchResult) -> Unit): Boolean {
        // Match a snapshot: a MatchResult reads its groups from the input lazily.
        val match = regex.find(source.toString()) ?: return false
        source.replace(match.range.first, match.range.last + 1, " ")
        apply(match)
        return true
    }

    if (alpha) match(DAY) {}
    if (digit) match(TIME) { fields.parseTimeFields(it) }
    // Like Date._parse, the first date pattern that matches ends the search.
    val dateParsers: List<() -> Boolean> =
        listOf(
            {
                alpha &&
                    digit &&
                    match(EU) {
                        fields.withEra(it.groups[3]?.value) {
                            fields.ymd(
                                it.groups[4]?.value,
                                monthNumber(it.groupValues[2]),
                                it.groupValues[1],
                            )
                        }
                    }
            },
            {
                alpha &&
                    digit &&
                    match(US) {
                        fields.withEra(it.groups[3]?.value) {
                            fields.ymd(
                                it.groups[4]?.value,
                                monthNumber(it.groupValues[1]),
                                it.groupValues[2],
                            )
                        }
                    }
            },
            {
                digit &&
                    dash &&
                    match(ISO) {
                        fields.ymd(it.groupValues[1], it.groupValues[2], it.groupValues[3])
                    }
            },
            {
                alpha &&
                    digit &&
                    dash &&
                    (match(VMS_DAY_FIRST) {
                        fields.ymd(
                            it.groupValues[3],
                            monthNumber(it.groupValues[2]),
                            it.groupValues[1],
                        )
                    } ||
                        match(VMS_MONTH_FIRST) {
                            fields.ymd(
                                it.groups[3]?.value,
                                monthNumber(it.groupValues[1]),
                                it.groupValues[2],
                            )
                        })
            },
            {
                digit &&
                    slash &&
                    match(SLASH) {
                        fields.ymd(it.groupValues[1], it.groupValues[2], it.groups[3]?.value)
                    }
            },
            {
                digit &&
                    dot &&
                    match(DOT) {
                        fields.ymd(it.groupValues[1], it.groupValues[2], it.groupValues[3])
                    }
            },
            { digit && fields.parseIsoWeekOrOrdinal(source, ::match) },
            { digit && match(YEAR) { fields.year = it.groupValues[1].toLong() } },
            { alpha && match(MONTH) { fields.month = monthNumber(it.groupValues[1]).toInt() } },
            { digit && match(MONTH_DAY) { fields.day = it.groupValues[1].toInt() } },
            { digit && match(DIGITS) { fields.parseDigits(it) } },
        )
    dateParsers.any { it() }
    if (alpha && BC.containsMatchIn(source)) fields.bc = true
    if (digit) {
        FRAGMENT.find(source)?.let {
            val value = it.groupValues[1].toInt()
            if (fields.hour != null && fields.day == null && value in 1..31) fields.day = value
            if (fields.day != null && fields.hour == null && value in 0..24) fields.hour = value
        }
    }
    fields.year?.let { year ->
        var adjusted = year
        if (fields.bc) adjusted = 1 - adjusted
        if (fields.century && adjusted in 0..99) adjusted += if (adjusted >= 69) 1900 else 2000
        fields.year = adjusted
    }
    return fields
}

private fun monthNumber(name: String): String =
    (MONTH_NAMES.indexOf(name.lowercase().take(3)) + 1).toString()

private inline fun DateFields.withEra(era: String?, apply: () -> Unit) {
    apply()
    if (era != null && era.startsWith("b", ignoreCase = true)) bc = true
}

private fun DateFields.parseTimeFields(match: MatchResult) {
    val time = TIME_FIELDS.find(match.groupValues[1]) ?: return
    var hour = time.groupValues[1].toInt()
    time.groups[2]?.let { minute = it.value.toInt() }
    time.groups[3]?.let { second = it.value.toInt() }
    time.groups[4]?.let { nanos = fractionNanos(it.value) }
    time.groups[5]?.let {
        hour %= 12
        if (it.value.equals("p", ignoreCase = true)) hour += 12
    }
    this.hour = hour
    match.groups[2]?.let { zone = it.value }
}

private fun fractionNanos(digits: String): Int =
    digits.take(NANOSECOND_DIGITS).padEnd(NANOSECOND_DIGITS, '0').toInt()

/** Ruby's `s3e`: decides which of three numbers is the year, month and day. */
private fun DateFields.ymd(yearText: String?, monthText: String?, dayText: String?) {
    var y = yearText
    var m = monthText
    var d = dayText
    if (y != null && m != null && d == null) {
        d = m
        m = y
        y = null
    }
    if (y == null) {
        if (d != null && d.length > 2) {
            y = d
            d = null
        }
        if (d != null && d.startsWith("'")) {
            y = d
            d = null
        }
    }
    if (y != null) {
        val start = y.indexOfFirst { it == '+' || it == '-' || it in '0'..'9' }
        if (start >= 0) {
            var end = if (y[start] == '+' || y[start] == '-') start + 1 else start
            while (end < y.length && y[end] in '0'..'9') end++
            if (end < y.length) {
                val original = y
                y = d
                d = original.substring(start)
            }
        }
    }
    if (m != null && (m.startsWith("'") || m.length > 2)) {
        val original = y
        y = m
        m = d
        d = original
    }
    if (d != null && (d.startsWith("'") || d.length > 2)) {
        val original = y
        y = d
        d = original
    }
    if (y != null) {
        val start = y.indexOfFirst { it == '+' || it == '-' || it in '0'..'9' }
        if (start >= 0) {
            val signed = y[start] == '+' || y[start] == '-'
            var end = if (signed) start + 1 else start
            val digitsStart = end
            while (end < y.length && y[end] in '0'..'9') end++
            if (signed || end - digitsStart > 2) century = false
            year = y.substring(start, end).toLong()
        }
    }
    m?.let { leadingDigits(it) }?.let { month = it }
    d?.let { leadingDigits(it) }?.let { day = it }
}

private fun leadingDigits(text: String): Int? {
    val start = text.indexOfFirst { it in '0'..'9' }
    if (start < 0) return null
    var end = start
    while (end < text.length && text[end] in '0'..'9') end++
    return text.substring(start, end).toInt()
}

private fun DateFields.parseIsoWeekOrOrdinal(
    source: CharSequence,
    match: (Regex, (MatchResult) -> Unit) -> Boolean,
): Boolean =
    // Week dates set only fields Time.parse ignores.
    match(ISO_WEEK) {} ||
        match(ISO_WEEKDAY) {} ||
        match(ISO_MONTH_DAY) { result ->
            result.groups[1]?.let { month = it.value.toInt() }
            day = result.groupValues[2].toInt()
        } ||
        match(ISO_MONTH) { result ->
            month = result.groupValues[1].toInt()
            result.groups[2]?.let { day = it.value.toInt() }
        } ||
        (!ISO_ORDINAL_GUARD.containsMatchIn(source) &&
            match(ISO_ORDINAL) {
                year = it.groupValues[1].toLong()
                yearDay = it.groupValues[2].toInt()
            }) ||
        (!ISO_YEAR_DAY_GUARD.containsMatchIn(source) &&
            match(ISO_YEAR_DAY) { yearDay = it.groupValues[1].toInt() })

/** Ruby's `parse_ddd`: runs of digits such as `20200615T143045`. */
private fun DateFields.parseDigits(match: MatchResult) {
    val sign = match.groupValues[1]
    val digits = match.groupValues[2]
    val time = match.groups[3]?.value
    val fraction = match.groups[4]?.value
    val secondsOnly = time == null && fraction != null
    val length = digits.length
    fun part(from: Int, size: Int) = digits.substring(from, from + size).toInt()
    fun tail(size: Int, offset: Int) =
        digits.substring(length - offset, length - offset + size).toInt()
    when (length) {
        2 -> if (secondsOnly) second = digits.toInt() else day = digits.toInt()
        4 ->
            if (secondsOnly) {
                second = tail(2, 2)
                minute = tail(2, 4)
            } else {
                month = part(0, 2)
                day = part(2, 2)
            }
        6 ->
            if (secondsOnly) {
                second = tail(2, 2)
                minute = tail(2, 4)
                hour = tail(2, 6)
            } else {
                year = (sign + digits.substring(0, 2)).toLong()
                month = part(2, 2)
                day = part(4, 2)
            }
        8,
        10,
        12,
        14 ->
            if (secondsOnly) {
                second = tail(2, 2)
                minute = tail(2, 4)
                hour = tail(2, 6)
                day = tail(2, 8)
                if (length >= 10) month = tail(2, 10)
                if (length == 12) year = (sign + digits.substring(0, 2)).toLong()
                if (length == 14) {
                    year = (sign + digits.substring(0, 4)).toLong()
                    century = false
                }
            } else {
                year = (sign + digits.substring(0, 4)).toLong()
                month = part(4, 2)
                day = part(6, 2)
                if (length >= 10) hour = part(8, 2)
                if (length >= 12) minute = part(10, 2)
                if (length >= 14) second = part(12, 2)
                century = false
            }
        3 ->
            if (secondsOnly) {
                second = part(1, 2)
                hour = part(0, 1)
            } else {
                yearDay = digits.toInt()
            }
        5 ->
            if (secondsOnly) {
                second = part(3, 2)
                minute = part(1, 2)
                hour = part(0, 1)
            } else {
                year = (sign + digits.substring(0, 2)).toLong()
                yearDay = part(2, 3)
            }
        7 ->
            if (secondsOnly) {
                second = part(5, 2)
                minute = part(3, 2)
                hour = part(1, 2)
                day = part(0, 1)
            } else {
                year = (sign + digits.substring(0, 4)).toLong()
                yearDay = part(4, 3)
                century = false
            }
    }
    if (time != null) {
        val size = time.length
        if (size == 2 || size == 4 || size == 6) {
            if (fraction != null) {
                second = time.substring(size - 2).toInt()
                if (size >= 4) minute = time.substring(size - 4, size - 2).toInt()
                if (size >= 6) hour = time.substring(0, 2).toInt()
            } else {
                hour = time.substring(0, 2).toInt()
                if (size >= 4) minute = time.substring(2, 4).toInt()
                if (size >= 6) second = time.substring(4, 6).toInt()
            }
        }
    }
    if (fraction != null) nanos = fractionNanos(fraction)
    match.groups[5]?.value?.let { zoneText ->
        zone =
            if (zoneText.startsWith("[")) {
                val inner = zoneText.substring(1, zoneText.length - 1)
                val name = inner.substringAfter(':', inner)
                if (name.firstOrNull()?.isDigit() == true) "+$name" else name
            } else {
                zoneText
            }
    }
}

/** Ruby's `Time.make_time` and `force_zone!`. */
private fun makeTime(fields: DateFields, clock: Clock): RubyTime? {
    with(fields) {
        if (
            year == null &&
                yearDay == null &&
                month == null &&
                day == null &&
                hour == null &&
                minute == null &&
                second == null &&
                nanos == null
        ) {
            return null
        }
    }
    val localZone = clock.zone
    val instantNow = clock.instant()
    val parsedYear = fields.year
    val zoneText = fields.zone
    val provisionalYear = parsedYear ?: instantNow.atZone(localZone).year.toLong()
    val offset = zoneText?.let { zoneOffset(it, provisionalYear, clock) }
    val now =
        if (offset != null) instantNow.atOffset(offset).toLocalDateTime()
        else instantNow.atZone(localZone).toLocalDateTime()

    val year = parsedYear ?: now.year.toLong()
    var month = fields.month
    var day = fields.day
    var hour = fields.hour
    var minute = fields.minute
    var second = fields.second
    var nanos = fields.nanos
    val yearDay = fields.yearDay
    run fill@{
        if (parsedYear != null) return@fill
        if (yearDay != null) return@fill
        if (month != null) return@fill
        month = now.monthValue
        if (day != null) return@fill
        day = now.dayOfMonth
        if (hour != null) return@fill
        hour = now.hour
        if (minute != null) return@fill
        minute = now.minute
        if (second != null) return@fill
        second = now.second
        if (nanos != null) return@fill
        nanos = now.nano
    }
    if (yearDay != null) {
        if (yearDay !in 1..366) return null
        val date = LocalDate.ofYearDay(Math.toIntExact(year), yearDay)
        month = date.monthValue
        day = date.dayOfMonth
    }
    val local =
        timeFields(
            year,
            month ?: 1,
            day ?: 1,
            hour ?: 0,
            minute ?: 0,
            second ?: 0,
            nanos ?: 0,
        ) ?: return null
    if (zoneText == null) return RubyTime.inZone(local.atZone(localZone))
    val resolvedOffset = if (year != provisionalYear) zoneOffset(zoneText, year, clock) else offset
    if (resolvedOffset == null) return RubyTime.inZone(local.atZone(localZone))
    val instant = local.atOffset(resolvedOffset).toInstant()
    if (UTC_ZONE.matches(zoneText)) return RubyTime.utc(instant.atZone(UTC))
    val inLocalZone = instant.atZone(localZone)
    return if (inLocalZone.offset == resolvedOffset) RubyTime.inZone(inLocalZone)
    else RubyTime.atFixedOffset(instant.atZone(resolvedOffset))
}

/** Ruby's `Time.utc` and `Time.local` argument rules: days and hour 24 roll over. */
private fun timeFields(
    year: Long,
    month: Int,
    day: Int,
    hour: Int,
    minute: Int,
    second: Int,
    nanos: Int,
): LocalDateTime? {
    if (
        month !in 1..12 || day !in 1..31 || hour !in 0..24 || minute !in 0..59 || second !in 0..60
    ) {
        return null
    }
    if (hour == 24 && (minute != 0 || second != 0 || nanos != 0)) return null
    return LocalDateTime.of(Math.toIntExact(year), month, 1, 0, 0)
        .plusDays(day - 1L)
        .plusHours(hour.toLong())
        .plusMinutes(minute.toLong())
        .plusSeconds(second.toLong())
        .plusNanos(nanos.toLong())
}

/** Ruby's `Time.zone_offset`, falling back to the local zone's own abbreviations. */
private fun zoneOffset(zone: String, year: Long, clock: Clock): ZoneOffset? {
    val name = zone.uppercase()
    NUMERIC_OFFSET.find(name)?.let {
        val sign = if (it.groupValues[1] == "-") -1 else 1
        val seconds =
            it.groupValues[2].toInt() * SECONDS_PER_HOUR +
                it.groupValues[4].toInt() * SECONDS_PER_MINUTE +
                (it.groups[5]?.value?.toInt() ?: 0)
        return ZoneOffset.ofTotalSeconds(sign * seconds)
    }
    if (HOUR_OFFSET.matches(name)) return ZoneOffset.ofHours(name.toInt())
    ZONE_OFFSETS[name]?.let {
        return ZoneOffset.ofHours(it)
    }
    for (month in intArrayOf(1, 7)) {
        val local = ZonedDateTime.of(Math.toIntExact(year), month, 1, 0, 0, 0, 0, clock.zone)
        if (zoneName(local).uppercase() == name && name.isNotEmpty()) return local.offset
    }
    return null
}
