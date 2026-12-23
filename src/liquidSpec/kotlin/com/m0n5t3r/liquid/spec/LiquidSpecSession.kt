package com.m0n5t3r.liquid.spec

import com.m0n5t3r.liquid.LiquidException
import com.m0n5t3r.liquid.LiquidFileSystem
import com.m0n5t3r.liquid.LiquidParseException
import com.m0n5t3r.liquid.LiquidResourceLimits
import com.m0n5t3r.liquid.LiquidTemplate
import java.time.Clock
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal class LiquidSpecSession {
    private var nextId = 0L
    private val templates = mutableMapOf<String, LiquidTemplate>()
    private val fileSystems = mutableMapOf<String, LiquidFileSystem>()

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
        } catch (e: LiquidException) {
            // A partial's parse error only surfaces while rendering.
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

        val files =
            when (val filesystem = params["filesystem"]) {
                null,
                JsonNull -> emptyMap()
                is JsonObject ->
                    filesystem.mapValues { (_, source) ->
                        (source as? JsonPrimitive)?.takeIf { it.isString }?.content
                            ?: return ProcessResult.Response(
                                errorResponse(
                                    id,
                                    CODE_INVALID_PARAMS,
                                    "Invalid params: filesystem values must be strings",
                                )
                            )
                    }
                else ->
                    return ProcessResult.Response(
                        errorResponse(
                            id,
                            CODE_INVALID_PARAMS,
                            "Invalid params: filesystem must be an object",
                        )
                    )
            }

        return try {
            val template = LiquidTemplate.compile(templateSource)
            val templateId = (++nextId).toString()
            templates[templateId] = template
            fileSystems[templateId] = LiquidFileSystem.of(files)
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

        val resourceLimits = options["resource_limits"]?.let(::resourceLimits)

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
        val clock =
            when (val currentTime = registersElement?.get("current_time")) {
                null -> Clock.systemDefaultZone()
                is JsonPrimitive if currentTime.isString -> specClock(currentTime.content)
                else ->
                    throw InvalidParamsException("Invalid params: current_time must be a string")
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

        val output = template.render(environment, clock, fileSystems[templateId], resourceLimits)
        return ProcessResult.Response(
            successResponse(
                id,
                buildJsonObject { put("output", output) },
            )
        )
    }
}

private const val RENDER_LENGTH_LIMIT = "render_length_limit"
private const val RENDER_SCORE_LIMIT = "render_score_limit"
private const val ASSIGN_SCORE_LIMIT = "assign_score_limit"
private const val CUMULATIVE_RENDER_SCORE_LIMIT = "cumulative_render_score_limit"
private const val CUMULATIVE_ASSIGN_SCORE_LIMIT = "cumulative_assign_score_limit"

private val RESOURCE_LIMIT_KEYS =
    setOf(
        RENDER_LENGTH_LIMIT,
        RENDER_SCORE_LIMIT,
        ASSIGN_SCORE_LIMIT,
        CUMULATIVE_RENDER_SCORE_LIMIT,
        CUMULATIVE_ASSIGN_SCORE_LIMIT,
    )

/**
 * liquid-spec's `resource_limits` option: Liquid::ResourceLimits' limits by name, each optional.
 */
private fun resourceLimits(element: JsonElement): LiquidResourceLimits? {
    if (element == JsonNull) return null
    if (element !is JsonObject) {
        throw InvalidParamsException("Invalid params: resource_limits must be an object")
    }
    val unknown = element.keys - RESOURCE_LIMIT_KEYS
    if (unknown.isNotEmpty()) {
        throw InvalidParamsException("Invalid params: unknown resource limit ${unknown.first()}")
    }
    fun limit(key: String): Long? {
        val value = element[key] ?: return null
        if (value == JsonNull) return null
        return (value as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
            ?: throw InvalidParamsException("Invalid params: $key must be an integer")
    }
    return LiquidResourceLimits(
        renderLengthLimit = limit(RENDER_LENGTH_LIMIT),
        renderScoreLimit = limit(RENDER_SCORE_LIMIT),
        assignScoreLimit = limit(ASSIGN_SCORE_LIMIT),
        cumulativeRenderScoreLimit = limit(CUMULATIVE_RENDER_SCORE_LIMIT),
        cumulativeAssignScoreLimit = limit(CUMULATIVE_ASSIGN_SCORE_LIMIT),
    )
}

/**
 * liquid-spec freezes `current_time` and runs Ruby with `TZ` at the same offset, so the clock's
 * zone is that offset; a zero offset is the UTC zone, which Ruby names `UTC`.
 */
private fun specClock(currentTime: String): Clock {
    val time =
        try {
            OffsetDateTime.parse(currentTime)
        } catch (_: DateTimeParseException) {
            throw InvalidParamsException(
                "Invalid params: current_time must be an ISO 8601 timestamp with an offset"
            )
        }
    val zone = if (time.offset.totalSeconds == 0) ZoneId.of("UTC") else time.offset
    return Clock.fixed(time.toInstant(), zone)
}
