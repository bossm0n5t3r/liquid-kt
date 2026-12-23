package com.m0n5t3r.boss.liquid

import java.util.Locale

/**
 * Supplies the source of the partials that `include` and `render` name. The name is passed as the
 * template wrote it; [read] returns null when there is no such partial.
 */
fun interface LiquidFileSystem {
    fun read(name: String): String?

    companion object {
        /**
         * A file system over [templates], following liquid-spec's lookup rules: names are compared
         * case-insensitively and `.liquid` is appended to keys and names that lack it. Paths are
         * not normalized, so `a/../b` only matches a key spelled the same way.
         */
        @JvmStatic
        fun of(templates: Map<String, String>): LiquidFileSystem {
            val files = templates.mapKeys { (name, _) -> normalize(name) }
            return LiquidFileSystem { name -> files[normalize(name)] }
        }

        private fun normalize(name: String): String {
            val lower = name.lowercase(Locale.ROOT)
            return if (lower.endsWith(".liquid")) lower else "$lower.liquid"
        }
    }
}
