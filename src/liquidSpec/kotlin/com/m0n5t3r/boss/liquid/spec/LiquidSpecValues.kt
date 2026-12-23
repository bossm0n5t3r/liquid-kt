package com.m0n5t3r.boss.liquid.spec

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

internal class InvalidParamsException(message: String) : RuntimeException(message)

internal fun jsonObjectToMap(obj: JsonObject): Map<String, Any?> = obj.mapValues {
    jsonElementToValue(it.value)
}

private fun jsonElementToValue(element: JsonElement): Any? =
    when (element) {
        is JsonNull -> null
        is JsonPrimitive -> jsonPrimitiveToValue(element)
        is JsonArray -> element.map { jsonElementToValue(it) }
        is JsonObject -> decodeJsonObject(element)
    }

private fun decodeJsonObject(obj: JsonObject): Any {
    val instantiate = obj["_instantiate"]
    if (instantiate != null) {
        val name =
            when {
                instantiate is JsonPrimitive && instantiate.isString -> instantiate.content

                else ->
                    throw InvalidParamsException("Invalid params: _instantiate must be a string")
            }

        val params =
            when (val paramsElement = obj["params"]) {
                null,
                JsonNull -> emptyMap()
                is JsonObject -> jsonObjectToMap(paramsElement)
                else -> throw InvalidParamsException("Invalid params: params must be an object")
            }

        return try {
            StandardDrops.create(name, params)
        } catch (e: IllegalArgumentException) {
            throw InvalidParamsException("Invalid params: ${e.message}")
        }
    }

    return obj.entries.associate { it.key to jsonElementToValue(it.value) }
}

private fun jsonPrimitiveToValue(primitive: JsonPrimitive): Any {
    if (primitive.isString) {
        return primitive.content
    }
    val content = primitive.content
    if (content == "true") return true
    if (content == "false") return false
    return if (content.any { it == '.' || it == 'e' || it == 'E' }) {
        content.toDouble()
    } else {
        content.toLongOrNull() ?: content.toBigInteger()
    }
}

internal fun stringOrNull(params: JsonObject, name: String): String? {
    val element = params[name] ?: return null
    return if (element is JsonPrimitive && element.isString) element.content else null
}

internal fun booleanOrNull(params: JsonObject, name: String): Boolean? {
    val element = params[name] ?: return null
    return if (element is JsonPrimitive && !element.isString) element.booleanOrNull else null
}
