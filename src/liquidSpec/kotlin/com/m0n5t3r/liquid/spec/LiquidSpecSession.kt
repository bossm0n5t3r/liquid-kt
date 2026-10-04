package com.m0n5t3r.liquid.spec

import com.m0n5t3r.liquid.LiquidParseException
import com.m0n5t3r.liquid.LiquidRenderException
import com.m0n5t3r.liquid.LiquidTemplate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class LiquidSpecSession {
    private var nextId = 0L
    private val templates = mutableMapOf<String, LiquidTemplate>()

    fun handleRequest(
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
        } catch (e: InvalidParamsException) {
            ProcessResult.Response(
                errorResponse(id, CODE_INVALID_PARAMS, e.message ?: "Invalid params")
            )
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
}
