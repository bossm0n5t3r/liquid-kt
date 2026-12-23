package com.m0n5t3r.boss.liquid.spec

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val JSON = Json
private val JSON_NUMBER = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")

// JsonElement parsing preserves bare literals; reject tokens outside the JSON value grammar.
private fun JsonElement.hasValidPrimitives(): Boolean =
    when (this) {
        JsonNull -> true
        is JsonPrimitive -> isString || booleanOrNull != null || JSON_NUMBER.matches(content)
        is JsonArray -> all { it.hasValidPrimitives() }
        is JsonObject -> values.all { it.hasValidPrimitives() }
    }

// JSON-RPC 2.0 standard error codes (parse error means invalid JSON, not Liquid syntax).
// https://www.jsonrpc.org/specification#error_object
private const val CODE_PARSE_ERROR = -32700
private const val CODE_INVALID_REQUEST = -32600
internal const val CODE_METHOD_NOT_FOUND = -32601
internal const val CODE_INVALID_PARAMS = -32602
internal const val CODE_INTERNAL_ERROR = -32603

// liquid-spec's legacy render error code, pinned to the revision used by conformance.
// https://github.com/Shopify/liquid-spec/blob/84bf25e0edbca5f7e530574788b0f875ab331f50/lib/liquid/spec/json_rpc/protocol.rb
// https://github.com/Shopify/liquid-spec/blob/84bf25e0edbca5f7e530574788b0f875ab331f50/docs/json-rpc-protocol.md#render
internal const val CODE_RENDER_ERROR = -32001

internal sealed class ProcessResult {
    data class Response(val element: JsonObject) : ProcessResult()

    object None : ProcessResult()

    object Quit : ProcessResult()
}

internal fun processLine(line: String, session: LiquidSpecSession): ProcessResult {
    val request: JsonElement =
        try {
            JSON.parseToJsonElement(line)
        } catch (_: Exception) {
            return ProcessResult.Response(errorResponse(JsonNull, CODE_PARSE_ERROR, "Parse error"))
        }

    if (!request.hasValidPrimitives()) {
        return ProcessResult.Response(errorResponse(JsonNull, CODE_PARSE_ERROR, "Parse error"))
    }

    if (request !is JsonObject) {
        return ProcessResult.Response(
            errorResponse(JsonNull, CODE_INVALID_REQUEST, "Invalid Request")
        )
    }

    val jsonrpc = request["jsonrpc"]
    if (jsonrpc !is JsonPrimitive || !jsonrpc.isString || jsonrpc.content != "2.0") {
        return ProcessResult.Response(
            errorResponse(request["id"] ?: JsonNull, CODE_INVALID_REQUEST, "Invalid Request")
        )
    }

    val methodElement = request["method"]
    if (methodElement == null || methodElement !is JsonPrimitive || !methodElement.isString) {
        return ProcessResult.Response(
            errorResponse(request["id"] ?: JsonNull, CODE_INVALID_REQUEST, "Invalid Request")
        )
    }

    val method = methodElement.content

    val id = request["id"]
    if (
        id != null &&
            id != JsonNull &&
            (id !is JsonPrimitive || (!id.isString && id.booleanOrNull != null))
    ) {
        return ProcessResult.Response(
            errorResponse(JsonNull, CODE_INVALID_REQUEST, "Invalid Request")
        )
    }
    if (method == "quit") return ProcessResult.Quit
    val result = session.handleRequest(id ?: JsonNull, method, request["params"])
    return if (id == null) ProcessResult.None else result
}

internal fun successResponse(id: JsonElement, result: JsonObject): JsonObject = buildJsonObject {
    put("jsonrpc", "2.0")
    put("id", id)
    put("result", result)
}

internal fun errorResponse(
    id: JsonElement,
    code: Int,
    message: String,
    data: JsonObject? = null,
): JsonObject = buildJsonObject {
    put("jsonrpc", "2.0")
    put("id", id)
    put(
        "error",
        buildJsonObject {
            put("code", code)
            put("message", message)
            if (data != null) {
                put("data", data)
            }
        },
    )
}
