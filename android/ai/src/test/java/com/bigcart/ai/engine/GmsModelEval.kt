package com.bigcart.ai.engine

import com.bigcart.ai.harness.CatalogItem
import com.bigcart.ai.harness.LlmEngine
import com.bigcart.ai.harness.ModelFormatException
import com.bigcart.ai.harness.ModelOutputParser
import com.bigcart.ai.harness.NoModelEngine
import com.bigcart.ai.harness.PromptBuilder
import com.bigcart.ai.harness.ShoppingAgent
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.Properties
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * GMS 모델 비교 평가. 크레딧을 쓰므로 평소 테스트에서는 건너뛴다.
 *   PowerShell: $env:GMS_EVAL="1"; ./gradlew :ai:testDebugUnitTest --tests "*GmsModelEval*"
 * 카탈로그: 서버 DB 시드(server 의 db 폴더 03_seed_product.sql, 푸드코트 제외) = 서버 GET /api/catalog 와 같은 상품.
 * 결과: ai/build/gms-eval/results.md
 */
class GmsModelEval {

    enum class Provider { OPENAI, ANTHROPIC, GEMINI }
    data class Model(val id: String, val credit: Int, val provider: Provider)

    private val models = listOf(
        Model("gpt-6-luna", 1, Provider.OPENAI),
        Model("gemini-2.5-flash-lite", 1, Provider.GEMINI),
        Model("claude-haiku-5-5", 1, Provider.ANTHROPIC),
        Model("gpt-4o-mini", 2, Provider.OPENAI),
        Model("gpt-5.6-luna", 3, Provider.OPENAI),
        Model("gpt-5.4-nano", 4, Provider.OPENAI),
        Model("gpt-4.1-mini", 4, Provider.OPENAI),
        Model("gemini-3.1-flash-lite", 4, Provider.GEMINI),
        Model("gemini-3.5-flash-lite", 5, Provider.GEMINI),
        Model("gpt-5.4-mini", 14, Provider.OPENAI),
        Model("gpt-4.1", 16, Provider.OPENAI),
        Model("gemini-3.5-flash", 18, Provider.GEMINI),
        Model("gpt-6.1-sol", 20, Provider.OPENAI),
        Model("gpt-6-sol", 20, Provider.OPENAI),
        Model("gpt-5.2", 20, Provider.OPENAI),
        Model("gpt-5.1", 20, Provider.OPENAI),
        Model("gpt-4o", 20, Provider.OPENAI),
        Model("gemini-3.6-flash", 20, Provider.GEMINI),
        Model("gemini-3.7-flash", 20, Provider.GEMINI),
        Model("gemini-3.8-flash", 20, Provider.GEMINI),
    )

    private val requests = listOf(
        "S1" to "우유랑 계란 아침용",
        "S2" to "2박3일 캠핑 고기 위주로 10만원",
        "S3" to "4인 가족 일주일 장보기 15만원",
        "C1" to "나는 아보카도 오일 잘 먹었는데 비슷하게 추천하는 리스트 알려줘",
        "C2" to "다이어트 중이라 고단백 위주로 담아줘, 단 거랑 과자는 빼고 10만원",
        "C3" to "아이가 견과류 알레르기가 있어. 견과류 들어간 건 빼고 아이 간식 3만원",
    )

    /** 호출 수·형식 오류·예외·시간을 세는 엔진 래퍼. */
    class EvalEngine(private val model: Model, private val key: String) : LlmEngine {
        var calls = 0; var formatErrors = 0; var httpErrors = 0; var millis = 0L; var rateLimited = 0; var sleptMs = 0L
        val errors = mutableListOf<String>()
        override suspend fun isAvailable() = true
        override suspend fun generate(prompt: String): String {
            calls++
            val t = System.currentTimeMillis()
            try {
                // GMS 의 Gemini 는 분당 호출 제한(429)이 빡빡해서, 평가에서는 기다렸다가 다시 부른다(최대 4번).
                var wait = 15_000L
                var result: String? = null
                repeat(5) { attempt ->
                    if (result != null) return@repeat
                    try { result = call(prompt) } catch (e: IllegalStateException) {
                        if (e.message?.startsWith("HTTP 429") != true || attempt == 4) throw e
                        rateLimited++; Thread.sleep(wait); sleptMs += wait; wait *= 2
                    }
                }
                val out = result!!
                runCatching { ModelOutputParser.parse(out) }.onFailure { if (it is ModelFormatException) formatErrors++ }
                return out
            } catch (e: Exception) {
                httpErrors++; errors += e.message.orEmpty().take(120); throw e
            } finally {
                millis += System.currentTimeMillis() - t
            }
        }

        private fun call(prompt: String): String {
            val (url, headers, body) = when (model.provider) {
                Provider.OPENAI -> Triple(
                    "https://gms.ssafy.io/gmsapi/api.openai.com/v1/chat/completions",
                    mapOf("Authorization" to "Bearer $key"), GmsLlmEngine.requestBody(model.id, prompt),
                )
                Provider.ANTHROPIC -> Triple(
                    "https://gms.ssafy.io/gmsapi/api.anthropic.com/v1/chat/completions",
                    mapOf("x-api-key" to key), GmsLlmEngine.requestBody(model.id, prompt),
                )
                Provider.GEMINI -> Triple(
                    "https://gms.ssafy.io/gmsapi/generativelanguage.googleapis.com/v1beta/models/${model.id}:generateContent",
                    mapOf("x-goog-api-key" to key), geminiBody(prompt),
                )
            }
            val conn = URI(url).toURL().openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.connectTimeout = 15_000; conn.readTimeout = 90_000
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.readText().orEmpty()
            if (code !in 200..299) error("HTTP $code ${text.take(100)}")
            return when (model.provider) {
                Provider.GEMINI -> geminiText(text)
                else -> GmsLlmEngine.parseContent(text)
            } ?: error("content 없음")
        }

        private fun geminiBody(prompt: String): String {
            val system = PromptBuilder.SYSTEM
            val user = prompt.removePrefix(system).trimStart()
            return buildJsonObject {
                put("system_instruction", buildJsonObject { put("parts", buildJsonArray { add(buildJsonObject { put("text", system) }) }) })
                put("contents", buildJsonArray {
                    add(buildJsonObject { put("role", "user"); put("parts", buildJsonArray { add(buildJsonObject { put("text", user) }) }) })
                })
            }.toString()
        }

        private fun geminiText(body: String): String? = runCatching {
            val parts = Json.parseToJsonElement(body).jsonObject["candidates"]!!.jsonArray[0].jsonObject["content"]!!
                .jsonObject["parts"]!!.jsonArray
            parts.mapNotNull { p ->
                val o = p.jsonObject
                if (o["thought"]?.jsonPrimitive?.contentOrNull == "true") null else o["text"]?.jsonPrimitive?.contentOrNull
            }.joinToString("")
        }.getOrNull()
    }

    private fun loadCatalog(): List<CatalogItem> {
        val f = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "server/src/main/resources/db/03_seed_product.sql") }.first { it.exists() }
        val q = "'((?:[^']|'')*)'"
        val row = Regex("""^\s*\((\d+), $q, $q, $q, (\d+), .*, $q\)[,;]\s*$""")
        return f.readLines(Charsets.UTF_8).mapNotNull { line ->
            row.find(line)?.groupValues?.let { g ->
                CatalogItem(g[1].toLong(), g[2].replace("''", "'"), g[3], g[5].toInt(), 0, g[6].split(',').map { it.trim() }.filter { it.isNotEmpty() })
            }
        }.filter { it.category != "푸드코트" }
    }

    private fun gmsKey(): String? {
        val f = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "local.properties") }.firstOrNull { it.exists() } ?: return null
        return Properties().apply { f.inputStream().use { load(it) } }.getProperty("bigcart.gmsApiKey")?.takeIf { it.isNotBlank() }
    }

    data class Row(val model: Model, val reqId: String, val line: String, val json: JsonObject)

    private fun runOne(model: Model?, key: String, catalog: List<CatalogItem>, reqId: String, request: String): Row {
        val engine = model?.let { EvalEngine(it, key) }
        val agent = ShoppingAgent(engine ?: NoModelEngine, catalog)
        val started = System.currentTimeMillis()
        val out = runBlocking { agent.run(request) }
        // 429 대기 시간은 빼고 잰다(실사용 응답 시간 비교용).
        val wall = System.currentTimeMillis() - started - (engine?.sleptMs ?: 0L)
        val m = model ?: Model("rule-based", 0, Provider.OPENAI)
        val json = buildJsonObject {
            put("model", m.id); put("credit", m.credit); put("req", reqId); put("request", request); put("wallMs", wall)
            engine?.let {
                put("calls", it.calls); put("formatErrors", it.formatErrors); put("httpErrors", it.httpErrors); put("rateLimited", it.rateLimited)
                put("errors", buildJsonArray { it.errors.forEach { e -> add(kotlinx.serialization.json.JsonPrimitive(e)) } })
            }
            when (out) {
                is ShoppingAgent.Outcome.Rejected -> { put("outcome", "REJECTED"); put("message", out.message) }
                is ShoppingAgent.Outcome.Recommended -> {
                    put("outcome", out.source.name); put("total", out.estimatedTotal); put("budget", out.constraints.budget ?: -1)
                    put("dropped", out.dropped.size)
                    put("items", buildJsonArray {
                        out.candidates.forEach { c ->
                            add(buildJsonObject { put("id", c.productId); put("name", c.name); put("category", c.category); put("qty", c.quantity); put("price", c.unitPrice); put("reason", c.reason) })
                        }
                    })
                }
            }
        }
        val items = (json["items"] as? JsonArray)?.joinToString(" / ") {
            val o = it.jsonObject
            "${o["name"]!!.jsonPrimitive.content}[${o["category"]!!.jsonPrimitive.content}] x${o["qty"]}"
        } ?: (json["message"]?.jsonPrimitive?.content ?: "")
        val line = "| ${m.id} | ${m.credit} | $reqId | ${json["outcome"]!!.jsonPrimitive.content} | ${engine?.calls ?: 0} | ${engine?.formatErrors ?: 0} | ${engine?.httpErrors ?: 0} | ${wall / 1000.0}s | ${json["total"] ?: ""} | ${json["dropped"] ?: ""} | $items |"
        println(line)
        return Row(m, reqId, line, json)
    }

    @Test
    fun compareModels() {
        assumeTrue("GMS_EVAL=1 일 때만 실행", System.getenv("GMS_EVAL") == "1")
        val key = gmsKey() ?: error("local.properties 에 bigcart.gmsApiKey 없음")
        val catalog = loadCatalog()
        println("catalog items = ${catalog.size}")
        val only = System.getenv("GMS_EVAL_MODELS")?.split(',')?.map { it.trim() }?.toSet()
        val targets = models.filter { only == null || it.id in only }

        val baseline = requests.map { (id, r) -> runOne(null, key, catalog, id, r) }
        val pool = Executors.newFixedThreadPool(System.getenv("GMS_EVAL_THREADS")?.toIntOrNull() ?: 5)
        val rows = targets.map { m ->
            pool.submit(Callable { requests.map { (id, r) -> runOne(m, key, catalog, id, r) } })
        }.flatMap { it.get() }
        pool.shutdown()

        val dir = File("build/gms-eval").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        File(dir, "results-$stamp.jsonl").writeText((baseline + rows).joinToString("\n") { it.json.toString() })
        File(dir, "results-$stamp.md").writeText(buildString {
            appendLine("catalog items = ${catalog.size}")
            appendLine("| model | credit | req | outcome | calls | fmtErr | httpErr | time | total | dropped | items |")
            appendLine("|---|---|---|---|---|---|---|---|---|---|---|")
            (baseline + rows).forEach { appendLine(it.line) }
        })
        println("written ${dir.absolutePath}")
    }
}
