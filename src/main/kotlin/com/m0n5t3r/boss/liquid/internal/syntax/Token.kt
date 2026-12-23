package com.m0n5t3r.boss.liquid.internal.syntax

import java.math.BigDecimal
import java.math.BigInteger

internal sealed interface Token

internal data class TString(val value: String, val line: Int, val quote: Char = '\'') : Token

internal data class TInteger(val value: BigInteger, val line: Int) : Token

internal data class TDecimal(val value: BigDecimal, val line: Int, val negativeZero: Boolean) :
    Token

internal data class TBoolean(val value: Boolean, val line: Int) : Token

internal data class TNil(val line: Int) : Token

internal data class TIdentifier(val name: String, val line: Int) : Token

internal data class TPipe(val line: Int) : Token

internal data class TDot(val line: Int) : Token

internal data class TRange(val line: Int) : Token

internal data class TOpenParenthesis(val line: Int) : Token

internal data class TCloseParenthesis(val line: Int) : Token

internal data class TOpenBracket(val line: Int) : Token

internal data class TCloseBracket(val line: Int) : Token

internal data class TColon(val line: Int) : Token

internal data class TComma(val line: Int) : Token

internal data class TEqualEqual(val line: Int) : Token

internal data class TNotEqual(val line: Int) : Token

internal data class TLess(val line: Int) : Token

internal data class TLessEqual(val line: Int) : Token

internal data class TGreater(val line: Int) : Token

internal data class TGreaterEqual(val line: Int) : Token

internal data class TEmpty(val line: Int) : Token

internal data class TBlank(val line: Int) : Token

internal data class TEof(val line: Int) : Token

internal data class TDash(val line: Int) : Token

internal data class TQuestion(val line: Int) : Token
