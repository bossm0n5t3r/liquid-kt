package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14.
class HtmlFilterTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `escape replaces the CGI escapeHTML characters`() {
        assertEquals(
            "&lt;a href=&#39;x&#39;&gt;Tom &amp; &quot;Jerry&quot;&lt;/a&gt;",
            render("{{ t | escape }}", mapOf("t" to "<a href='x'>Tom & \"Jerry\"</a>")),
        )
        assertEquals(
            "|5|[1, &quot;a&quot;, nil]",
            render(
                "{{ nil | escape }}|{{ 5 | h }}|{{ list | escape }}",
                mapOf("list" to listOf(1, "a", null)),
            ),
        )
    }

    @Test
    fun `escape_once keeps existing entities`() {
        assertEquals(
            "&amp; &amp; &#39; &copy; &amp;x1; &lt;b&gt;|",
            render("{{ \"&amp; & &#39; &copy; &x1; <b>\" | escape_once }}|{{ nil | escape_once }}"),
        )
    }

    @Test
    fun `url_encode and url_decode follow CGI`() {
        assertEquals(
            "a+b%26c%3Dd%2F%C3%A9~%2A_.-|",
            render("{{ \"a b&c=d/é~*_.-\" | url_encode }}|{{ nil | url_encode }}"),
        )
        assertEquals(
            "a b c/%zz✅|",
            render("{{ \"a+b%20c%2F%zz%e2%9c%85\" | url_decode }}|{{ nil | url_decode }}"),
        )
        assertEquals(
            "invalid byte sequence in UTF-8",
            assertFailsWith<LiquidRenderException> { render("{{ \"%ff\" | url_decode }}") }.message,
        )
    }

    @Test
    fun `strip_html removes tags and script, style and comment blocks`() {
        val html =
            "<p>Hi <b>there</b></p><script>x()</script><!-- c --><STYLE>s</STYLE>" +
                "<style>p{}</style>a<br\n/>b"
        assertEquals("Hi theresab", render("{{ html | strip_html }}", mapOf("html" to html)))
    }
}
