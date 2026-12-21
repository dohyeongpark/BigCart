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

    /** 모델이 고른 한 줄: 후보표 번호, 수량, 고른 이유(검사 전 원문, 없을 수 있음). */
    data class Pick(val number: Int, val quantity: Int, val reason: String? = null)

    /** 선택 결과 전체: 고른 것들 + 사용자에게 할 말(검사 전 원문). */
    data class Selection(val picks: List<Pick>, val say: String? = null)

    /**
     * 선택 결과. {"pick":[[1,2,"이유"],[4,1]],"say":"..."} 또는 {"pick":[1,4]}(수량 1).
     * 이유·say 는 없어도 형식 오류가 아니다(하네스 문구로 대신한다). 숫자 자리에 "2" 같은 문자열 숫자도 받는다.
     */
    fun parseSelection(output: String): Selection {
        val obj = extractJsonObject(output) ?: throw ModelFormatException("JSON 객체가 없음")
        val pick = obj["pick"] as? JsonArray ?: throw ModelFormatException("pick 배열 없음")
        val picks = pick.mapNotNull { e ->
            when (e) {
                is JsonArray -> {
                    val n = e.getOrNull(0).asInt() ?: return@mapNotNull null
                    val q = e.getOrNull(1).asInt() ?: 1
                    val reason = (e.getOrNull(2) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                    Pick(n, q, reason)
                }
                is JsonObject -> {
                    val n = (e["n"] ?: e["no"] ?: e["번호"]).asInt() ?: return@mapNotNull null
                    Pick(n, (e["q"] ?: e["qty"] ?: e["수량"]).asInt() ?: 1, ((e["why"] ?: e["reason"] ?: e["이유"]) as? JsonPrimitive)?.contentOrNull)
                }
                is JsonPrimitive -> e.asInt()?.let { Pick(it, 1) }
                else -> null
            }
        }
        val say = (obj["say"] as? JsonPrimitive)?.contentOrNull
        return Selection(picks, say)
    }

    /** 번호·수량만(이전 형식 호환, 기기 평가 도구용). */
    fun parsePick(output: String): List<Pair<Int, Int>> = parseSelection(output).picks.map { it.number to it.quantity }

    private fun kotlinx.serialization.json.JsonElement?.asInt(): Int? =
        (this as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.trim()?.toIntOrNull() }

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
