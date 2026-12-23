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
     * 선택 결과. {"pick":[[1,"이유"],[4,"이유",2]],"say":"..."} 또는 {"pick":[1,4]}(수량 1).
     * 이유·say 는 없어도 형식 오류가 아니다(하네스 문구로 대신한다). 숫자 자리에 "2" 같은 문자열 숫자도 받는다.
     */
    fun parseSelection(output: String): Selection {
        val obj = extractJsonObject(output)?.takeIf { "pick" in it } ?: return salvageSelection(output) ?: throw ModelFormatException("JSON 객체가 없음")
        val pick = obj["pick"] as? JsonArray ?: throw ModelFormatException("pick 배열 없음")
        val picks = pick.mapNotNull { e ->
            when (e) {
                is JsonArray -> {
                    val n = e.getOrNull(0).asInt() ?: return@mapNotNull null
                    // [번호,"이유"] 또는 [번호,"이유",수량]. 이전 형식 [번호,수량,"이유"] 도 받는다.
                    val rest = e.drop(1)
                    val q = rest.firstNotNullOfOrNull { it.asInt() } ?: 1
                    val reason = rest.filterIsInstance<JsonPrimitive>().firstOrNull { it.isString && it.asInt() == null }?.contentOrNull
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

    private val PICK_CHUNK = Regex("""(?:[{\[]\s*(?:"n"\s*:\s*)?|"n"\s*:\s*)"?(\d{1,3})(?=\D)([^{}\[\]]*)""")
    private val PICK_QTY = Regex(""""q"\s*:\s*"?(\d{1,3})""")
    private val SAY = Regex(""""say"\s*:\s*"((?:[^"\\]|\\.)*)"""")
    private val KOREAN_STRING = Regex(""""([^"]*[가-힣][^"]*)"""")

    /**
     * 작은 모델은 괄호나 따옴표를 하나씩 빠뜨린다(2026-12-22 에뮬레이터 측정: 추천 대부분이 이 때문에 규칙 기반으로 넘어갔다).
     * 번호와 이유가 읽히면 살려 쓴다. 번호는 후보표로, 문장은 ModelTextGuard 로 다시 검사하므로 잘못 읽어도 없는 상품은 나오지 않는다.
     * 수량은 "q" 라고 분명히 쓴 것만 받는다. 아니면 1.
     */
    private fun salvageSelection(output: String): Selection? {
        val start = output.indexOf("\"pick\"").takeIf { it >= 0 } ?: return null
        val say = SAY.find(output, start)
        val body = output.substring(start, say?.range?.first?.takeIf { it > start } ?: output.length)
        val picks = PICK_CHUNK.findAll(body).mapNotNull { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val rest = m.groupValues[2]
            Pick(n, PICK_QTY.find(rest)?.groupValues?.get(1)?.toIntOrNull() ?: 1, KOREAN_STRING.find(rest)?.groupValues?.get(1))
        }.toList()
        return if (picks.isEmpty()) null else Selection(picks, say?.groupValues?.get(1))
    }

    /** 번호·수량만(이전 형식 호환, 기기 평가 도구용). */
    fun parsePick(output: String): List<Pair<Int, Int>> = parseSelection(output).picks.map { it.number to it.quantity }

    private fun kotlinx.serialization.json.JsonElement?.asInt(): Int? =
        (this as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.trim()?.toIntOrNull() }

    enum class Intent { RECOMMEND, CHANGE, MORE, CHEAPER, QUESTION, CHAT, ASK, OFF }

    /** 말뜻 파악 결과(검사 전). [find]·[not] 은 상품 단어일 뿐이라 카탈로그에서 다시 찾고, [say] 는 ModelTextGuard 를 거친다. */
    data class Understanding(
        val intent: Intent,
        val want: String? = null,
        val find: List<String> = emptyList(),
        val not: List<String> = emptyList(),
        val say: String? = null,
        /** 고객이 알레르기가 있다고 한 재료. 앱이 기억해 두고 그 재료의 상품을 뺀다. */
        val allergy: List<String> = emptyList(),
    )

    private const val MAX_WORDS = 6

    /** 의도가 없거나 모르는 값이면 형식 오류. 나머지는 없어도 된다. */
    fun parseUnderstanding(output: String): Understanding {
        val obj = extractJsonObject(output) ?: throw ModelFormatException("JSON 객체가 없음")
        val name = obj.text("intent") ?: throw ModelFormatException("intent 없음")
        val intent = Intent.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: Intent.QUESTION.takeIf { name.equals("find", ignoreCase = true) } // "라면 있어?" 를 가끔 find 라고 쓴다.
            ?: throw ModelFormatException("모르는 intent: $name")
        return Understanding(intent, obj.text("want"), obj.strings("find").take(MAX_WORDS), obj.strings("not").take(MAX_WORDS), obj.text("say"), obj.strings("allergy").take(MAX_WORDS))
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

    /** 배열 대신 "라면" 하나만 쓴 것도 받는다. */
    private fun JsonObject.strings(key: String): List<String> = when (val v = this[key]) {
        is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        is JsonPrimitive -> listOfNotNull(v.contentOrNull)
        else -> emptyList()
    }.map { it.trim().take(20) }.filter(String::isNotEmpty).distinct()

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
