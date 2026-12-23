package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals

// Expected values were rendered with the reference Ruby Liquid 5.14.
class BlankBodyTest {
    private val environment = mapOf("a" to listOf(1, 2), "t" to true, "f" to false)

    private val cases =
        listOf(
            "[{% if t %}\n  {% assign x = 1 %}\n  {% capture c %} a {% endcapture %}\n{% endif %}]" to
                "[]",
            "[{% if t %} {% else %} {% endif %}|{% unless f %} {% endunless %}]" to "[|]",
            "[{% if t %} x {% elsif f %} {% endif %}|{% if f %} x {% elsif t %} {% endif %}]" to
                "[ x | ]",
            "[{% for x in a %} {% comment %}c{% endcomment %} {% # note %} {% else %} {% endfor %}]" to
                "[]",
            "[{% for x in a %} {{ x }} {% endfor %}|{% for x in a %} {{ }} {% endfor %}]" to
                "[ 1  2 |    ]",
            "[{% case 1 %}{% when 1 %} {% assign y = 2 %} {% else %} {% endcase %}{{ y }}]" to
                "[2]",
            "[{% case 1 %} p {% when 1 %} {% endcase %}]" to "[ ]",
            "[{% if t %} {% raw %}{% endraw %} {% endif %}|{% if t %} {% raw %} {% endraw %} {% endif %}]" to
                "[|   ]",
            "[{% if t %} {% doc %}{% enddoc %} {% endif %}|{% if t %} {% doc %}x{% enddoc %} {% endif %}]" to
                "[|  ]",
            "[{% if t %} {% if f %} x {% endif %} {% endif %}|{% if t %} {% if t %} {% endif %} {% endif %}]" to
                "[  |]",
            "[{% if t %} {% tablerow x in a %} {% endtablerow %} {% endif %}]" to
                "[<tr class=\"row1\">\n<td class=\"col1\"> </td><td class=\"col2\"> </td></tr>\n]",
            "[{% if t %} {% ifchanged %} {% endifchanged %} {% endif %}|{% if t %} {% cycle 'a' %} {% endif %}]" to
                "[ | a ]",
            "[{% for x in a %} {% break %} {% endfor %}|{% if t %} {% liquid assign z = 1 %} {% endif %}]" to
                "[ |]",
            "[{% capture c %} {% endcapture %}{{ c }}| {% assign q = 1 %} ]" to "[ |  ]",
        )

    @Test
    fun `blank block bodies drop their whitespace`() {
        for ((source, expected) in cases) {
            assertEquals(expected, LiquidTemplate.compile(source).render(environment), source)
        }
    }
}
