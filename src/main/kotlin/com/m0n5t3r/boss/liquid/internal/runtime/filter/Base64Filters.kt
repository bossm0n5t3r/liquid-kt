package com.m0n5t3r.boss.liquid.internal.runtime.filter

import com.m0n5t3r.boss.liquid.LiquidRenderException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Base64

/** Ruby's `Base64` module as Liquid's base64 filters use it; `nil` encodes and decodes to "". */
internal object Base64Filters {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    fun encode(value: Any?, line: Int): String =
        Base64.getEncoder().encodeToString(liquidString(value, line).toByteArray(Charsets.UTF_8))

    // urlsafe_encode64 keeps the `=` padding.
    fun urlSafeEncode(value: Any?, line: Int): String =
        Base64.getUrlEncoder().encodeToString(liquidString(value, line).toByteArray(Charsets.UTF_8))

    fun decode(value: Any?, line: Int): String =
        strictDecode(liquidString(value, line), "base64_decode", line)

    // urlsafe_decode64 maps `-_` to `+/` and pads an unpadded input before decoding strictly.
    fun urlSafeDecode(value: Any?, line: Int): String {
        var text = liquidString(value, line).replace('-', '+').replace('_', '/')
        if (!text.endsWith("=") && text.length % 4 != 0) {
            text = text.padEnd(text.length + 4 - text.length % 4, '=')
        }
        return strictDecode(text, "base64_url_safe_decode", line)
    }

    private fun strictDecode(text: String, filter: String, line: Int): String {
        val bytes =
            try {
                require(text.length % 4 == 0)
                val decoded = Base64.getDecoder().decode(text)
                if (text.endsWith('=')) {
                    // Ruby requires the unused low bits of the last Base64 digit to be zero.
                    val padding = if (text.endsWith("==")) 2 else 1
                    val digit = ALPHABET.indexOf(text[text.lastIndex - padding])
                    val unusedBitsMask = (1 shl (2 * padding)) - 1
                    require((digit and unusedBitsMask) == 0)
                }
                decoded
            } catch (_: IllegalArgumentException) {
                throw LiquidRenderException("invalid base64 provided to $filter", line)
            }
        // Ruby keeps bytes that are not UTF-8 as a binary string; Latin-1 keeps one char per byte.
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charsets.ISO_8859_1)
        }
    }
}
