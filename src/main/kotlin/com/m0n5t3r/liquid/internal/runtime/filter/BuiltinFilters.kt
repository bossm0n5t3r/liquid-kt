package com.m0n5t3r.liquid.internal.runtime.filter

import com.m0n5t3r.liquid.LiquidRenderException
import com.m0n5t3r.liquid.internal.runtime.number
import java.time.Clock

/**
 * The built-in filter table. Each filter declares its arity like the Ruby method it mirrors: the
 * input counts as the first argument, and keyword arguments arrive as one trailing hash.
 */
internal object BuiltinFilters {
    private const val DEFAULT_TRUNCATION_SUFFIX = "..."

    private class Call(
        val input: Any?,
        private val arguments: List<Any?>,
        val line: Int,
        val clock: Clock,
    ) {
        operator fun get(index: Int): Any? = arguments[index]

        fun has(index: Int): Boolean = index < arguments.size

        fun or(index: Int, default: Any?): Any? = if (has(index)) arguments[index] else default

        fun number(index: Int): Number = number(arguments[index], line)

        fun inputNumber(): Number = number(input, line)
    }

    private class Filter(val required: Int, val optional: Int, val apply: (Call) -> Any?)

    private fun filter(required: Int = 0, optional: Int = 0, apply: (Call) -> Any?) =
        Filter(required, optional, apply)

    private val filters: Map<String, Filter> =
        mapOf(
            // Strings
            "upcase" to filter { StringFilters.upcase(it.input, it.line) },
            "downcase" to filter { StringFilters.downcase(it.input, it.line) },
            "capitalize" to filter { StringFilters.capitalize(it.input, it.line) },
            "append" to filter(1) { StringFilters.append(it.input, it[0], it.line) },
            "prepend" to filter(1) { StringFilters.prepend(it.input, it[0], it.line) },
            "strip" to filter { StringFilters.strip(it.input, it.line) },
            "squish" to filter { StringFilters.squish(it.input, it.line) },
            "lstrip" to filter { StringFilters.lstrip(it.input, it.line) },
            "rstrip" to filter { StringFilters.rstrip(it.input, it.line) },
            "strip_newlines" to filter { StringFilters.stripNewlines(it.input, it.line) },
            "newline_to_br" to filter { StringFilters.newlineToBr(it.input, it.line) },
            "replace" to
                filter(1, 1) { StringFilters.replace(it.input, it[0], it.or(1, ""), it.line) },
            "replace_first" to
                filter(1, 1) { StringFilters.replaceFirst(it.input, it[0], it.or(1, ""), it.line) },
            "replace_last" to
                filter(2) { StringFilters.replaceLast(it.input, it[0], it[1], it.line) },
            "remove" to filter(1) { StringFilters.replace(it.input, it[0], "", it.line) },
            "remove_first" to
                filter(1) { StringFilters.replaceFirst(it.input, it[0], "", it.line) },
            "remove_last" to filter(1) { StringFilters.replaceLast(it.input, it[0], "", it.line) },
            "split" to filter(1) { StringFilters.split(it.input, it[0], it.line) },
            "slice" to
                filter(1, 1) { StringFilters.slice(it.input, it[0], it.or(1, null), it.line) },
            "truncate" to
                filter(0, 2) {
                    StringFilters.truncate(
                        it.input,
                        it.or(0, 50),
                        it.or(1, DEFAULT_TRUNCATION_SUFFIX),
                        it.line,
                    )
                },
            "truncatewords" to
                filter(0, 2) {
                    StringFilters.truncateWords(
                        it.input,
                        it.or(0, 15),
                        it.or(1, DEFAULT_TRUNCATION_SUFFIX),
                        it.line,
                    )
                },
            // Dates
            "date" to filter(1) { DateFilters.date(it.input, it[0], it.clock, it.line) },
            // HTML and URLs
            "escape" to filter { HtmlFilters.escape(it.input, it.line) },
            "h" to filter { HtmlFilters.escape(it.input, it.line) },
            "escape_once" to filter { HtmlFilters.escapeOnce(it.input, it.line) },
            "strip_html" to filter { HtmlFilters.stripHtml(it.input, it.line) },
            "url_encode" to filter { HtmlFilters.urlEncode(it.input, it.line) },
            "url_decode" to filter { HtmlFilters.urlDecode(it.input, it.line) },
            "base64_encode" to filter { Base64Filters.encode(it.input, it.line) },
            "base64_decode" to filter { Base64Filters.decode(it.input, it.line) },
            "base64_url_safe_encode" to filter { Base64Filters.urlSafeEncode(it.input, it.line) },
            "base64_url_safe_decode" to filter { Base64Filters.urlSafeDecode(it.input, it.line) },
            // Numbers
            "plus" to filter(1) { NumericFilters.plus(it.inputNumber(), it.number(0)) },
            "minus" to filter(1) { NumericFilters.minus(it.inputNumber(), it.number(0)) },
            "times" to filter(1) { NumericFilters.times(it.inputNumber(), it.number(0)) },
            "divided_by" to
                filter(1) { NumericFilters.dividedBy(it.inputNumber(), it.number(0), it.line) },
            "modulo" to
                filter(1) { NumericFilters.modulo(it.inputNumber(), it.number(0), it.line) },
            "abs" to filter { NumericFilters.abs(it.inputNumber()) },
            "round" to filter(0, 1) { NumericFilters.round(it.input, it.or(0, 0), it.line) },
            "ceil" to filter { NumericFilters.ceil(it.input, it.line) },
            "floor" to filter { NumericFilters.floor(it.input, it.line) },
            "at_least" to filter(1) { NumericFilters.atLeast(it.input, it[0], it.line) },
            "at_most" to filter(1) { NumericFilters.atMost(it.input, it[0], it.line) },
            // Collections
            "size" to filter { CollectionFilters.size(it.input) },
            "join" to filter(0, 1) { CollectionFilters.join(it.input, it.or(0, " "), it.line) },
            "first" to filter { CollectionFilters.first(it.input) },
            "last" to filter { CollectionFilters.last(it.input) },
            "reverse" to filter { CollectionFilters.reverse(it.input, it.line) },
            "concat" to filter(1) { CollectionFilters.concat(it.input, it[0], it.line) },
            "compact" to
                filter(0, 1) {
                    CollectionFilters.compact(it.input, it.or(0, null), it.has(0), it.line)
                },
            "uniq" to
                filter(0, 1) {
                    CollectionFilters.uniq(it.input, it.or(0, null), it.has(0), it.line)
                },
            "sum" to filter(0, 1) { CollectionFilters.sum(it.input, it.or(0, null), it.line) },
            "map" to filter(1) { CollectionFilters.map(it.input, it[0], it.line) },
            "where" to
                filter(1, 1) {
                    CollectionFilters.where(it.input, it[0], it.or(1, null), it.has(1), it.line)
                },
            "reject" to
                filter(1, 1) {
                    CollectionFilters.reject(it.input, it[0], it.or(1, null), it.has(1), it.line)
                },
            "has" to
                filter(1, 1) {
                    CollectionFilters.has(it.input, it[0], it.or(1, null), it.has(1), it.line)
                },
            "find" to
                filter(1, 1) {
                    CollectionFilters.find(it.input, it[0], it.or(1, null), it.has(1), it.line)
                },
            "find_index" to
                filter(1, 1) {
                    CollectionFilters.findIndex(it.input, it[0], it.or(1, null), it.has(1), it.line)
                },
            "sort" to
                filter(0, 1) {
                    CollectionFilters.sort(it.input, it.or(0, null), it.has(0), it.line)
                },
            "sort_natural" to
                filter(0, 1) {
                    CollectionFilters.sortNatural(it.input, it.or(0, null), it.has(0), it.line)
                },
            "default" to
                filter(0, 2) { CollectionFilters.default(it.input, it.or(0, ""), it.or(1, null)) },
        )

    fun isBuiltin(name: String): Boolean = name in filters

    fun apply(name: String, input: Any?, arguments: List<Any?>, line: Int, clock: Clock): Any? {
        val filter = filters.getValue(name)
        val given = arguments.size + 1
        val required = filter.required + 1
        val maximum = required + filter.optional
        if (given !in required..maximum) {
            val expected = if (filter.optional == 0) "$required" else "$required..$maximum"
            throw LiquidRenderException(
                "wrong number of arguments (given $given, expected $expected)",
                line,
            )
        }
        return filter.apply(Call(input, arguments, line, clock))
    }
}
