package com.bigcart.ai.harness

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

class ModelFormatException(message: String) : Exception(message)

/**
 * 모델 출력 파서. 앞뒤 잡담이나 ```json 펜스가 붙어도 첫 번째 JSON 객체만 읽는다.
 * 형식이 틀리면 [ModelFormatException] → 하네스가 재시도, 3회 실패 시 규칙 기반.
 */
object ModelOutputParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** 선택 결과: 후보표 번호 → 수량. {"pick":[[1,2],[4,1]]} 또는 {"pick":[1,4]}(수량 1). 같은 번호는 수량을 합친다. */
    fun parsePick(output: String): List<Pair<Int, Int>> {
        val obj = extractJsonObject(output) ?: throw ModelFormatException("JSON 객체가 없음")
        val pick = obj["pick"] as? JsonArray ?: throw ModelFormatException("pick 배열 없음")
        return pick.mapNotNull { e ->
            when (e) {
                is JsonArray -> {
                    val n = (e.getOrNull(0) as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
                    val q = (e.getOrNull(1) as? JsonPrimitive)?.intOrNull ?: 1
                    n to q
                }
                is JsonPrimitive -> e.intOrNull?.let { it to 1 }
                else -> null
            }
        }
    }

    /** 계획 결과: 카테고리와 검색어. 둘 다 비면 형식 오류. */
    fun parsePlan(output: String): Pair<List<String>, List<String>> {
        val obj = extractJsonObject(output) ?: throw ModelFormatException("JSON 객체가 없음")
        val slots = obj.strings("slots")
        val q = obj.strings("q")
        if (slots.isEmpty() && q.isEmpty()) throw ModelFormatException("slots·q 없음")
        return slots to q
    }

    private fun JsonObject.strings(key: String): List<String> =
        (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }.orEmpty()

    private fun extractJsonObject(text: String): JsonObject? {
        var start = text.indexOf('{')
        while (start >= 0) {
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
                        runCatching { json.parseToJsonElement(text.substring(start, i + 1)).jsonObject }.getOrNull()?.let { return it }
                        break
                    }
                }
            }
            start = text.indexOf('{', start + 1)
        }
        return null
    }
}
