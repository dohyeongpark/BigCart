package com.bigcart.ai.harness

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** 모델이 호출할 수 있는 도구. */
sealed interface ToolCall {
    data class SearchProducts(val query: String, val category: String?, val maxPrice: Int?) : ToolCall
    data class AddCandidate(val productId: Long, val quantity: Int, val reason: String) : ToolCall
    data object Finish : ToolCall
}

class ModelFormatException(message: String) : Exception(message)

/**
 * 모델 출력 한 턴을 도구 호출로 바꾼다. 형식: {"tool":"...","args":{...}}
 * 앞뒤에 잡담이나 ```json 펜스가 붙어도 첫 번째 JSON 객체만 읽는다.
 */
object ModelOutputParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(output: String): ToolCall {
        val obj = extractJsonObject(output) ?: throw ModelFormatException("JSON 객체가 없음")
        val tool = obj["tool"]?.jsonPrimitive?.contentOrNull ?: throw ModelFormatException("tool 필드 없음")
        val args = runCatching { obj["args"]?.jsonObject }.getOrNull() ?: JsonObject(emptyMap())
        return when (tool) {
            "searchProducts" -> ToolCall.SearchProducts(
                query = args.str("query") ?: throw ModelFormatException("query 없음"),
                category = args.str("category")?.takeIf { it.isNotBlank() },
                maxPrice = args["maxPrice"]?.jsonPrimitive?.intOrNull,
            )
            "addCandidate" -> ToolCall.AddCandidate(
                productId = args["productId"]?.jsonPrimitive?.longOrNull ?: throw ModelFormatException("productId 없음"),
                quantity = args["qty"]?.jsonPrimitive?.intOrNull ?: 1,
                reason = args.str("reason").orEmpty(),
            )
            "finish" -> ToolCall.Finish
            else -> throw ModelFormatException("알 수 없는 도구: $tool")
        }
    }

    private fun JsonObject.str(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()

    private fun extractJsonObject(text: String): JsonObject? {
        val start = text.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until text.length) {
            val c = text[i]
            if (inString) {
                when {
                    escape -> escape = false
                    c == '\\' -> escape = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> if (--depth == 0) {
                    return runCatching { json.parseToJsonElement(text.substring(start, i + 1)).jsonObject }.getOrNull()
                }
            }
        }
        return null
    }
}
