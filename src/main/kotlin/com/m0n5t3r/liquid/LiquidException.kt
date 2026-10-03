package com.m0n5t3r.liquid

sealed class LiquidException(message: String, val line: Int) : RuntimeException(message)

class LiquidParseException(message: String, line: Int) : LiquidException(message, line)

class LiquidRenderException(message: String, line: Int) : LiquidException(message, line)
