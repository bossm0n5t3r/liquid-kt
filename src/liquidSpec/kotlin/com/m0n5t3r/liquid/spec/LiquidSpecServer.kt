package com.m0n5t3r.liquid.spec

import com.m0n5t3r.liquid.LiquidParseException
import com.m0n5t3r.liquid.LiquidRenderException
import com.m0n5t3r.liquid.LiquidTemplate
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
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
private const val CODE_METHOD_NOT_FOUND = -32601
private const val CODE_INVALID_PARAMS = -32602
private const val CODE_INTERNAL_ERROR = -32603

// liquid-spec's legacy render error code, pinned to the revision used by conformance.
// https://github.com/Shopify/liquid-spec/blob/84bf25e0edbca5f7e530574788b0f875ab331f50/lib/liquid/spec/json_rpc/protocol.rb
// https://github.com/Shopify/liquid-spec/blob/84bf25e0edbca5f7e530574788b0f875ab331f50/docs/json-rpc-protocol.md#render
private const val CODE_RENDER_ERROR = -32001

private sealed class ProcessResult {
    data class Response(val element: JsonObject) : ProcessResult()

    object None : ProcessResult()

    object Quit : ProcessResult()
}

object LiquidSpecServer {
    private var nextId = 0L
    private val templates = mutableMapOf<String, LiquidTemplate>()

    fun run() {
        val reader = BufferedReader(InputStreamReader(System.`in`, Charsets.UTF_8))
        val writer = OutputStreamWriter(System.out, Charsets.UTF_8)
        writer.use { out ->
            var running = true
            while (running) {
                val line = reader.readLine() ?: break
                when (val result = processLine(line)) {
                    is ProcessResult.Quit -> running = false
                    is ProcessResult.Response -> {
                        out.write(JSON.encodeToString(JsonElement.serializer(), result.element))
                        out.write("\n")
                        out.flush()
                    }

                    is ProcessResult.None -> Unit
                }
            }
        }
    }

    private fun processLine(line: String): ProcessResult {
        val request: JsonElement =
            try {
                JSON.parseToJsonElement(line)
            } catch (e: Exception) {
                return ProcessResult.Response(
                    errorResponse(JsonNull, CODE_PARSE_ERROR, "Parse error")
                )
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
        val result = handleRequest(id ?: JsonNull, method, request["params"])
        return if (id == null) ProcessResult.None else result
    }

    private fun handleRequest(
        id: JsonElement,
        method: String,
        paramsElement: JsonElement?,
    ): ProcessResult {
        if (paramsElement != null && paramsElement !is JsonObject) {
            return ProcessResult.Response(errorResponse(id, CODE_INVALID_PARAMS, "Invalid params"))
        }
        val params = paramsElement ?: JsonObject(emptyMap())

        return try {
            when (method) {
                "initialize" -> {
                    val version = params["version"]
                    if (version != null && version != JsonPrimitive("1.0")) {
                        ProcessResult.Response(
                            errorResponse(id, CODE_INVALID_PARAMS, "Unsupported protocol version")
                        )
                    } else {
                        ProcessResult.Response(successResponse(id, handleInitialize()))
                    }
                }

                "compile" -> handleCompile(id, params)
                "render" -> handleRender(id, params)
                else ->
                    ProcessResult.Response(
                        errorResponse(id, CODE_METHOD_NOT_FOUND, "Method not found: $method")
                    )
            }
        } catch (e: LiquidRenderException) {
            ProcessResult.Response(
                errorResponse(
                    id,
                    CODE_RENDER_ERROR,
                    "Render error",
                    buildJsonObject {
                        put("type", "render_error")
                        put("message", e.message ?: "Render error")
                        put("line", e.line)
                    },
                )
            )
        } catch (e: Exception) {
            System.err.println("Unexpected error: ${e.message}")
            ProcessResult.Response(
                errorResponse(
                    id,
                    CODE_INTERNAL_ERROR,
                    "Internal error",
                    buildJsonObject {
                        put("type", "error")
                        put("message", e.message ?: "Internal error")
                    },
                )
            )
        }
    }

    private fun handleInitialize(): JsonObject = buildJsonObject {
        put("version", "1.0")
        put("implementation", "liquid-kt")
        put("features", JsonArray(emptyList()))
    }

    private fun handleCompile(id: JsonElement, params: JsonObject): ProcessResult {
        val templateSource =
            stringOrNull(params, "template")
                ?: return ProcessResult.Response(
                    errorResponse(
                        id,
                        CODE_INVALID_PARAMS,
                        "Invalid params: template must be a string",
                    )
                )

        val optionsElement = params["options"]
        if (optionsElement != null && optionsElement !is JsonObject) {
            return ProcessResult.Response(
                errorResponse(id, CODE_INVALID_PARAMS, "Invalid params: options must be an object")
            )
        }
        val options = optionsElement ?: JsonObject(emptyMap())

        val mode = stringOrNull(options, "error_mode")
        if (mode == null && options["error_mode"] != null && options["error_mode"] != JsonNull) {
            return ProcessResult.Response(
                errorResponse(
                    id,
                    CODE_INVALID_PARAMS,
                    "Invalid params: error_mode must be a string",
                )
            )
        }
        if (mode != null && mode != "strict2") {
            return ProcessResult.Response(
                errorResponse(
                    id,
                    CODE_INVALID_PARAMS,
                    "Invalid params: unsupported error_mode '$mode'",
                )
            )
        }

        val lineNumbers = booleanOrNull(options, "line_numbers")
        if (lineNumbers == null && options.containsKey("line_numbers")) {
            return ProcessResult.Response(
                errorResponse(
                    id,
                    CODE_INVALID_PARAMS,
                    "Invalid params: line_numbers must be a boolean",
                )
            )
        }

        val filesystem = params["filesystem"]
        if (filesystem != null && (filesystem !is JsonObject || filesystem.isNotEmpty())) {
            return ProcessResult.Response(
                errorResponse(
                    id,
                    CODE_INVALID_PARAMS,
                    "Invalid params: nonempty filesystem not supported",
                )
            )
        }

        return try {
            val template = LiquidTemplate.compile(templateSource)
            val templateId = (++nextId).toString()
            templates[templateId] = template
            ProcessResult.Response(
                successResponse(
                    id,
                    buildJsonObject { put("template_id", templateId) },
                )
            )
        } catch (e: LiquidParseException) {
            ProcessResult.Response(
                successResponse(
                    id,
                    buildJsonObject {
                        put("template_id", JsonNull)
                        put(
                            "error",
                            buildJsonObject {
                                put("type", "parse_error")
                                put("message", e.message ?: "Parse error")
                                put("line", e.line)
                            },
                        )
                    },
                )
            )
        }
    }

    private fun handleRender(id: JsonElement, params: JsonObject): ProcessResult {
        val templateIdElement =
            params["template_id"]
                ?: return ProcessResult.Response(
                    errorResponse(id, CODE_INVALID_PARAMS, "Invalid params: missing template_id")
                )
        val templateId =
            when {
                templateIdElement is JsonPrimitive && templateIdElement.isString ->
                    templateIdElement.content

                else -> null
            }
                ?: return ProcessResult.Response(
                    errorResponse(
                        id,
                        CODE_INVALID_PARAMS,
                        "Invalid params: template_id must be a string",
                    )
                )

        val template =
            templates[templateId]
                ?: return ProcessResult.Response(
                    errorResponse(id, CODE_INVALID_PARAMS, "Invalid params: unknown template_id")
                )

        val optionsElement = params["options"]
        if (optionsElement != null && optionsElement !is JsonObject) {
            return ProcessResult.Response(
                errorResponse(id, CODE_INVALID_PARAMS, "Invalid params: options must be an object")
            )
        }
        val options = optionsElement ?: JsonObject(emptyMap())

        val strictErrorsElement = options["strict_errors"]
        if (strictErrorsElement != null) {
            if (
                strictErrorsElement !is JsonPrimitive ||
                    strictErrorsElement.isString ||
                    strictErrorsElement.booleanOrNull == null
            ) {
                return ProcessResult.Response(
                    errorResponse(
                        id,
                        CODE_INVALID_PARAMS,
                        "Invalid params: strict_errors must be a boolean",
                    )
                )
            }
            if (strictErrorsElement.booleanOrNull == false) {
                return ProcessResult.Response(
                    errorResponse(
                        id,
                        CODE_INVALID_PARAMS,
                        "Invalid params: strict_errors=false not supported",
                    )
                )
            }
        }

        if (options.containsKey("resource_limits")) {
            return ProcessResult.Response(
                errorResponse(
                    id,
                    CODE_INVALID_PARAMS,
                    "Invalid params: resource_limits not supported",
                )
            )
        }

        val registersElement = options["registers"]
        if (registersElement != null && registersElement !is JsonObject) {
            return ProcessResult.Response(
                errorResponse(
                    id,
                    CODE_INVALID_PARAMS,
                    "Invalid params: registers must be an object",
                )
            )
        }
        val currentTime = registersElement?.get("current_time")
        if (
            currentTime != null &&
                currentTime != JsonNull &&
                (currentTime !is JsonPrimitive || !currentTime.isString)
        ) {
            return ProcessResult.Response(
                errorResponse(
                    id,
                    CODE_INVALID_PARAMS,
                    "Invalid params: current_time must be a string",
                )
            )
        }
        val environmentElement = params["environment"]
        if (environmentElement != null && environmentElement !is JsonObject) {
            return ProcessResult.Response(
                errorResponse(
                    id,
                    CODE_INVALID_PARAMS,
                    "Invalid params: environment must be an object",
                )
            )
        }
        val environment = jsonObjectToMap(environmentElement ?: JsonObject(emptyMap()))

        val output = template.render(environment)
        return ProcessResult.Response(
            successResponse(
                id,
                buildJsonObject { put("output", output) },
            )
        )
    }

    private fun jsonObjectToMap(obj: JsonObject): Map<String, Any?> = obj.mapValues {
        jsonElementToValue(it.value)
    }

    private fun jsonElementToValue(element: JsonElement): Any? =
        when (element) {
            is JsonNull -> null
            is JsonPrimitive -> jsonPrimitiveToValue(element)
            is JsonArray -> element.map { jsonElementToValue(it) }
            is JsonObject -> element.entries.associate { it.key to jsonElementToValue(it.value) }
        }

    private fun jsonPrimitiveToValue(primitive: JsonPrimitive): Any? {
        if (primitive.isString) {
            return primitive.content
        }
        val content = primitive.content
        if (content == "true") return true
        if (content == "false") return false
        return if (content.any { it == '.' || it == 'e' || it == 'E' }) {
            content.toBigDecimal()
        } else {
            content.toLongOrNull() ?: content.toBigInteger()
        }
    }

    private fun stringOrNull(params: JsonObject, name: String): String? {
        val element = params[name] ?: return null
        return if (element is JsonPrimitive && element.isString) element.content else null
    }

    private fun booleanOrNull(params: JsonObject, name: String): Boolean? {
        val element = params[name] ?: return null
        return if (element is JsonPrimitive && !element.isString) element.booleanOrNull else null
    }

    private fun successResponse(id: JsonElement, result: JsonObject): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }

    private fun errorResponse(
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
}

fun main() {
    LiquidSpecServer.run()
}
