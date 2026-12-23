package com.m0n5t3r.boss.liquid.internal.runtime.filter

import com.m0n5t3r.boss.liquid.LiquidRenderException
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

// CGI.escapeHTML's table, which Liquid's escape filters share.
private val HTML_ESCAPE =
    mapOf('&' to "&amp;", '>' to "&gt;", '<' to "&lt;", '"' to "&quot;", '\'' to "&#39;")

// Liquid's HTML_ESCAPE_ONCE_REGEXP: an ampersand that does not start an entity.
private val HTML_ESCAPE_ONCE = Regex("""["><']|&(?!([a-zA-Z]+|(#\d+));)""")

private val STRIP_HTML_BLOCKS =
    Regex("""<script.*?</script>|<!--.*?-->|<style.*?</style>""", RegexOption.DOT_MATCHES_ALL)

private val STRIP_HTML_TAGS = Regex("<.*?>", RegexOption.DOT_MATCHES_ALL)

// The bytes CGI.escape leaves as they are; a space becomes `+`.
private fun isUrlSafe(byte: Int): Boolean =
    byte in 'a'.code..'z'.code ||
        byte in 'A'.code..'Z'.code ||
        byte in '0'.code..'9'.code ||
        byte == '_'.code ||
        byte == '.'.code ||
        byte == '-'.code ||
        byte == '~'.code

internal object HtmlFilters {
    fun escape(value: Any?, line: Int): String? =
        if (value == null) null else escapeHtml(liquidString(value, line))

    fun escapeOnce(value: Any?, line: Int): String =
        liquidString(value, line).replace(HTML_ESCAPE_ONCE) { HTML_ESCAPE.getValue(it.value[0]) }

    fun stripHtml(value: Any?, line: Int): String =
        liquidString(value, line).replace(STRIP_HTML_BLOCKS, "").replace(STRIP_HTML_TAGS, "")

    /** CGI.escape over UTF-8 bytes, with uppercase hex. */
    fun urlEncode(value: Any?, line: Int): String? {
        if (value == null) return null
        return buildString {
            for (byte in liquidString(value, line).toByteArray(Charsets.UTF_8)) {
                val unsigned = byte.toInt() and 0xff
                when {
                    unsigned == ' '.code -> append('+')
                    isUrlSafe(unsigned) -> append(unsigned.toChar())
                    else -> append('%').append("%02X".format(unsigned))
                }
            }
        }
    }

    /** CGI.unescape: `+` is a space and only well-formed `%XX` sequences are decoded. */
    fun urlDecode(value: Any?, line: Int): String? {
        if (value == null) return null
        val bytes = liquidString(value, line).replace('+', ' ').toByteArray(Charsets.UTF_8)
        val decoded = ByteArrayOutputStream(bytes.size)
        var index = 0
        while (index < bytes.size) {
            val high = if (index + 2 < bytes.size) hexDigit(bytes[index + 1]) else -1
            val low = if (index + 2 < bytes.size) hexDigit(bytes[index + 2]) else -1
            if (bytes[index] == '%'.code.toByte() && high >= 0 && low >= 0) {
                decoded.write(high * 16 + low)
                index += 3
            } else {
                decoded.write(bytes[index].toInt())
                index++
            }
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(decoded.toByteArray()))
                .toString()
        } catch (_: CharacterCodingException) {
            throw LiquidRenderException("invalid byte sequence in UTF-8", line)
        }
    }

    private fun escapeHtml(text: String): String = buildString {
        for (c in text) append(HTML_ESCAPE[c] ?: c)
    }

    private fun hexDigit(byte: Byte): Int = Character.digit(byte.toInt().toChar(), 16)
}
