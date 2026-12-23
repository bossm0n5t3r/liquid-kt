package com.m0n5t3r.boss.liquid

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14, with TZ set to the zone
// and Time.now frozen at the clock's instant.
class DateFilterTest {
    private val now = Instant.parse("2024-01-01T00:01:58Z")

    private fun date(input: Any?, format: String, zone: String = "UTC"): String =
        LiquidTemplate.compile("{{ x | date: f }}")
            .render(mapOf("x" to input, "f" to format), Clock.fixed(now, ZoneId.of(zone)))

    @Test
    fun `parses date strings like Ruby Time parse`() {
        assertEquals(
            "2020-06-15 14:30 -0400 |1592245800",
            date("2020-06-15 14:30:00 -0400", "%Y-%m-%d %H:%M %z %Z|%s"),
        )
        assertEquals(
            "14:30:45.123 +09:00|123456000|123",
            date("2020-06-15T14:30:45.123456+09:00", "%H:%M:%S.%L %:z|%N|%3N"),
        )
        assertEquals(
            "Fri Jul 16 01:00:00 2004|07/16/04|2004-07-16|01:00:00 AM|16-JUL-2004",
            date("Fri Jul 16 01:00:00 2004", "%c|%D|%F|%r|%v"),
        )
        assertEquals("16 July 2004", date("16 Jul 2004", "%d %B %Y"))
        val dates =
            mapOf(
                "Jul 16, 2004" to "2004-07-16",
                "16/07/2004" to "2004-07-16",
                "1/2/3" to "2001-02-03",
                "99-01-02" to "1999-01-02",
                "2020-166" to "2020-06-14",
                "june 5th" to "2024-06-05",
                "June" to "2024-06-01",
                "2020-02-30" to "2020-03-01",
            )
        for ((input, expected) in dates) assertEquals(expected, date(input, "%F"), input)
        assertEquals("2020-06-15 14:30:45", date("20200615T143045", "%F %T"))
        assertEquals("2024-01-01 14:30", date("14:30", "%F %R"))
        assertEquals("2020-06-16 00:00:00", date("2020-06-15 24:00", "%F %T"))
        assertEquals("14:30:00", date("2020-06-15 2:30pm", "%T"))
    }

    @Test
    fun `input that is not a date passes through`() {
        for (input in listOf("07/16/2004", "abc", "Monday")) {
            assertEquals(input, date(input, "%F"))
        }
        assertEquals(
            "||1.5|true|1",
            listOf(null, "", 1.5, true, listOf(1)).joinToString("|") { date(it, "%Y") },
        )
        assertEquals(
            "2020-06-15|2020-06-15",
            LiquidTemplate.compile("{{ '2020-06-15' | date: nil }}|{{ '2020-06-15' | date: '' }}")
                .render(),
        )
    }

    @Test
    fun `digit strings and integers are Unix timestamps`() {
        assertEquals("1970-01-01", date("2020", "%F"))
        assertEquals("2006-07-05 20:29:15 KST", date(1152098955, "%F %T %Z", "Asia/Seoul"))
        assertEquals("1969-12-31", date(-86400, "%F"))
    }

    @Test
    fun `now and today come from the clock`() {
        assertEquals("2024-01-01 09:01:58 KST", date("now", "%F %T %Z", "Asia/Seoul"))
        assertEquals("2024-01-01", date("Today", "%F"))
    }

    @Test
    fun `zones follow the local zone like Ruby`() {
        assertEquals(
            "2020-06-15 00:00:00 +0900 KST",
            date("2020-06-15", "%F %T %z %Z", "Asia/Seoul"),
        )
        assertEquals("14:30:00 +0000 UTC", date("2020-06-15 14:30 UTC", "%T %z %Z", "Asia/Seoul"))
        assertEquals("14:30:00 +0000 []", date("2020-06-15 14:30 GMT", "%T %z [%Z]", "Asia/Seoul"))
        assertEquals("14:30:00 KST", date("2020-06-15 14:30 +0900", "%T %Z", "Asia/Seoul"))
        assertEquals("14:30:00 +0900 KST", date("2020-06-15 14:30 kst", "%T %z %Z", "Asia/Seoul"))
        assertEquals("14:30:00 +0000 UTC", date("2020-06-15 14:30 KST", "%T %z %Z"))
        assertEquals(
            "14:30:00 -0400 EDT",
            date("2020-06-15 14:30 EDT", "%T %z %Z", "America/New_York"),
        )
        assertEquals(
            "14:30:00 -0400 []",
            date("2020-01-15 14:30 EDT", "%T %z [%Z]", "America/New_York"),
        )
    }

    @Test
    fun `an empty bracketed zone name uses the clock zone`() {
        assertEquals("2020-01-02 +0900 KST", date("20200102[1:]", "%F %z %Z", "Asia/Seoul"))
    }

    @Test
    fun `strftime offsets use ASCII digits and accept up to three colons`() {
        val original = Locale.getDefault(Locale.Category.FORMAT)
        try {
            Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag("ar-EG"))
            assertEquals(
                "+0530|+05:30|+05:30:00|+05:30|%::::z",
                date("2020-01-02T03:00:00+05:30", "%z|%:z|%::z|%:::z|%::::z"),
            )
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, original)
        }
    }

    @Test
    fun `strftime flags widths and modifiers`() {
        assertEquals(
            "5| 6|05|FRI|JUNE|am|AM|    Friday|Friday|00005| 9|+000000000|      +000| +0:00|" +
                "+00:00:00|+00|  %|FRI JUN  5 09:03:04 2020|  06/05/20|%Q|%+|20|05|%EOd|%:y|%E",
            date(
                "2020-06-05 09:03:04",
                "%-d|%_m|%0e|%^a|%#B|%#p|%^P|%10A|%-10A|%05d|%_H|%010z|%_10z|%_:z|%::z|%:::z|" +
                    "%3%|%^c|%10D|%Q|%+|%Ey|%Od|%EOd|%:y|%E",
            ),
        )
        assertEquals(
            "2020 20 01 52 52 1 1 364 20 19",
            date("2019-12-30", "%G %g %V %U %W %u %w %j %C %y"),
        )
    }

    @Test
    fun `a format ending inside a directive is invalid`() {
        for (format in listOf("%", "%5", "%-")) {
            assertEquals(
                "invalid format: $format",
                assertFailsWith<LiquidRenderException> { date("2020-06-15", format) }.message,
            )
        }
    }

    @Test
    fun `java time values are dates`() {
        val seoul = ZoneId.of("Asia/Seoul")
        assertEquals(
            "2020-06-15 14:30 KST",
            date(ZonedDateTime.of(2020, 6, 15, 14, 30, 0, 0, seoul), "%F %R %Z"),
        )
        assertEquals(
            "2020-06-15 00:00 +0900",
            date(LocalDate.of(2020, 6, 15), "%F %R %z", "Asia/Seoul"),
        )
        assertEquals("2020-06-15 14:30", date(LocalDateTime.of(2020, 6, 15, 14, 30), "%F %R"))
        assertEquals("2024-01-01 09:01", date(now, "%F %R", "Asia/Seoul"))
    }
}
