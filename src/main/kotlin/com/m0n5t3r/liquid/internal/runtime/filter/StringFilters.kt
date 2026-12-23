package com.m0n5t3r.liquid.internal.runtime.filter

import com.m0n5t3r.liquid.LiquidDrop
import com.m0n5t3r.liquid.internal.runtime.RUBY_ASCII_WHITESPACE
import com.m0n5t3r.liquid.internal.runtime.RUBY_STRIP_WHITESPACE
import java.math.BigInteger

private val NEWLINE = Regex("\r?\n")

internal object StringFilters {
    fun upcase(value: Any?, line: Int): String = liquidString(value, line).uppercase()

    fun downcase(value: Any?, line: Int): String = liquidString(value, line).lowercase()

    fun capitalize(value: Any?, line: Int): String {
        val text = liquidString(value, line).lowercase()
        if (text.isEmpty()) return text
        val first = text.codePointAt(0)
        if (Character.isBmpCodePoint(first)) return text.replaceFirstChar { it.titlecase() }
        return buildString {
            appendCodePoint(Character.toTitleCase(first))
            append(text, Character.charCount(first), text.length)
        }
    }

    fun append(value: Any?, suffix: Any?, line: Int): String =
        liquidString(value, line) + liquidString(suffix, line)

    fun prepend(value: Any?, prefix: Any?, line: Int): String =
        liquidString(prefix, line) + liquidString(value, line)

    fun strip(value: Any?, line: Int): String =
        liquidString(value, line).trim { it in RUBY_STRIP_WHITESPACE }

    fun squish(value: Any?, line: Int): String? =
        if (value == null) null
        else
            liquidString(value, line).trim { it in RUBY_STRIP_WHITESPACE }.replace(RUBY_SPACES, " ")

    fun lstrip(value: Any?, line: Int): String =
        liquidString(value, line).trimStart { it in RUBY_STRIP_WHITESPACE }

    fun rstrip(value: Any?, line: Int): String =
        liquidString(value, line).trimEnd { it in RUBY_STRIP_WHITESPACE }

    fun stripNewlines(value: Any?, line: Int): String =
        liquidString(value, line).replace(NEWLINE, "")

    fun newlineToBr(value: Any?, line: Int): String =
        liquidString(value, line).replace(NEWLINE, "<br />\n")

    fun replace(value: Any?, search: Any?, replacement: Any?, line: Int): String =
        liquidString(value, line)
            .replace(liquidString(search, line), liquidString(replacement, line))

    fun replaceFirst(value: Any?, search: Any?, replacement: Any?, line: Int): String =
        liquidString(value, line)
            .replaceFirst(liquidString(search, line), liquidString(replacement, line))

    fun replaceLast(value: Any?, search: Any?, replacement: Any?, line: Int): String {
        val text = liquidString(value, line)
        val target = liquidString(search, line)
        val index = text.lastIndexOf(target)
        if (index < 0) return text
        return text.substring(0, index) +
            liquidString(replacement, line) +
            text.substring(index + target.length)
    }

    /** Ruby's `String#split`: `" "` splits on whitespace runs, `""` into characters. */
    fun split(value: Any?, pattern: Any?, line: Int): List<String> {
        val text = liquidString(value, line)
        val separator = liquidString(pattern, line)
        if (text.isEmpty()) return emptyList()
        val parts =
            when (separator) {
                " " -> awkSplit(text, limit = null)
                "" -> codePoints(text)
                else -> text.split(separator)
            }
        return parts.dropLastWhile { it.isEmpty() }
    }

    fun slice(value: Any?, offset: Any?, length: Any?, line: Int): Any {
        val start = liquidInteger(offset, line)
        val count = if (length == null) BigInteger.ONE else liquidInteger(length, line)
        return if (value !is LiquidDrop && (value is List<*> || value is Array<*>)) {
            val list = if (value is Array<*>) value.asList() else value as List<*>
            sliceRange(list.size, start, count)?.let { list.subList(it.first, it.last + 1) }
                ?: emptyList<Any?>()
        } else {
            val characters = codePoints(liquidString(value, line))
            sliceRange(characters.size, start, count)?.let {
                characters.subList(it.first, it.last + 1).joinToString("")
            } ?: ""
        }
    }

    fun truncate(value: Any?, length: Any?, ellipsis: Any?, line: Int): String? {
        if (value == null) return null
        val characters = codePoints(liquidString(value, line))
        val limit = liquidInteger(length, line)
        val suffix = liquidString(ellipsis, line)
        if (characters.size.toBigInteger() <= limit) return characters.joinToString("")
        val keep =
            (limit - suffix.codePointCount(0, suffix.length).toBigInteger())
                .max(BigInteger.ZERO)
                .min(characters.size.toBigInteger())
                .toInt()
        return characters.subList(0, keep).joinToString("") + suffix
    }

    fun truncateWords(value: Any?, words: Any?, ellipsis: Any?, line: Int): String? {
        if (value == null) return null
        val text = liquidString(value, line)
        var count = liquidInteger(words, line)
        if (count.signum() <= 0) count = BigInteger.ONE
        if (count >= text.length.toBigInteger()) return text
        val wordList = awkSplit(text, limit = count.toInt() + 1)
        if (wordList.size <= count.toInt()) return text
        return wordList.dropLast(1).joinToString(" ") + liquidString(ellipsis, line)
    }

    private fun codePoints(text: String): List<String> =
        text.codePoints().toArray().map { String(Character.toChars(it)) }

    // Ruby's awk-mode split: skips leading whitespace and, with a limit, keeps the remainder.
    private fun awkSplit(text: String, limit: Int?): List<String> {
        val result = mutableListOf<String>()
        var skip = true
        var begin = 0
        var end = 0
        var index = 0
        while (index < text.length) {
            val whitespace = text[index] in RUBY_ASCII_WHITESPACE
            index++
            if (skip) {
                if (whitespace) begin = index
                else {
                    end = index
                    skip = false
                    if (limit != null && limit <= result.size + 1) break
                }
            } else if (whitespace) {
                result.add(text.substring(begin, end))
                skip = true
                begin = index
            } else {
                end = index
            }
        }
        if (text.isNotEmpty() && (limit != null || text.length > begin)) {
            result.add(text.substring(begin))
        }
        return result
    }

    // Ruby's `slice(start, length)` bounds: nil when the start is out of range or length < 0.
    private fun sliceRange(size: Int, start: BigInteger, length: BigInteger): IntRange? {
        val total = size.toBigInteger()
        val from = if (start.signum() < 0) start + total else start
        if (length.signum() < 0 || from.signum() < 0 || from > total) return null
        val to = (from + length).min(total)
        return from.toInt() until to.toInt()
    }
}

private val RUBY_SPACES = Regex("[$RUBY_ASCII_WHITESPACE]+")
