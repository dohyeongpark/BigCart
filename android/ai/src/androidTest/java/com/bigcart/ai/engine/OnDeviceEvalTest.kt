package com.bigcart.ai.engine

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bigcart.ai.harness.CatalogItem
import com.bigcart.ai.harness.LlmEngine
import com.bigcart.ai.harness.ModelFormatException
import com.bigcart.ai.harness.ModelOutputParser
import com.bigcart.ai.harness.PromptBuilder
import com.bigcart.ai.harness.ShoppingAgent
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 온디바이스 모델 성능 측정. 이전 클라우드 모델 비교(docs/ai/AI_model_analysis.md)와 같은 요청 6개·같은 카탈로그(서버 시드 391개)를 쓴다.
 *
 * 실행 순서:
 *   ./gradlew :ai:installDebugAndroidTest
 *   adb push 모델.litertlm /sdcard/Android/data/com.bigcart.ai.test/files/llm/
 *   adb shell am instrument -w -e class com.bigcart.ai.engine.OnDeviceEvalTest com.bigcart.ai.test/androidx.test.runner.AndroidJUnitRunner
 *   (특정 모델만: -e models 파일1,파일2)
 * 결과: /sdcard/Android/data/com.bigcart.ai.test/files/eval 의 ondevice-시각.jsonl, logcat 태그 OnDeviceEval.
 * 모델 파일이 없으면 건너뛴다.
 */
@RunWith(AndroidJUnit4::class)
class OnDeviceEvalTest {

    private val requests = listOf(
        "S1" to "우유랑 계란 아침용",
        "S2" to "2박3일 캠핑 고기 위주로 10만원",
        "S3" to "4인 가족 일주일 장보기 15만원",
        "C1" to "나는 아보카도 오일 잘 먹었는데 비슷하게 추천하는 리스트 알려줘",
        "C2" to "다이어트 중이라 고단백 위주로 담아줘, 단 거랑 과자는 빼고 10만원",
        "C3" to "아이가 견과류 알레르기가 있어. 견과류 들어간 건 빼고 아이 간식 3만원",
    )

    private class Counting(private val inner: LlmEngine) : LlmEngine {
        var calls = 0; var formatErrors = 0; var errors = mutableListOf<String>()
        override suspend fun isAvailable() = inner.isAvailable()
        override suspend fun generate(system: String, user: String): String {
            calls++
            return try {
                inner.generate(system, user).also { out ->
                    try { if (system == PromptBuilder.UNDERSTAND_SYSTEM) ModelOutputParser.parseUnderstanding(out) else ModelOutputParser.parsePick(out) } catch (e: ModelFormatException) {
                        formatErrors++; errors += "형식: " + out.take(80).replace('\n', ' ')
                    }
                }
            } catch (e: Throwable) {
                errors += (e.message ?: e.javaClass.simpleName).take(120); throw e
            }
        }
    }

    private fun loadCatalog(): List<CatalogItem> {
        val text = InstrumentationRegistry.getInstrumentation().context.assets.open("eval_catalog.json")
            .bufferedReader(Charsets.UTF_8).readText()
        return Json.parseToJsonElement(text).jsonArray.map { e ->
            val o = e.jsonObject
            CatalogItem(
                id = o["id"]!!.jsonPrimitive.long,
                name = o["name"]!!.jsonPrimitive.content,
                category = o["category"]!!.jsonPrimitive.content,
                price = o["price"]!!.jsonPrimitive.int,
                popularity = 0,
                keywords = o["keywords"]!!.jsonArray.map { it.jsonPrimitive.content },
            )
        }
    }

    @Test
    fun measureModels() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        val wanted = args.getString("models")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
        val files = LiteRtLmEngine.modelDirs(context)
            .flatMap { it.listFiles { f -> f.name.endsWith(".litertlm") }?.toList().orEmpty() }
            .distinctBy { it.name }
            .filter { wanted == null || it.name in wanted }
            .sortedBy { it.length() }
        Log.i(TAG, "model dirs=${LiteRtLmEngine.modelDirs(context)} files=${files.map { it.name }}")
        assumeTrue("모델 파일 없음", files.isNotEmpty())

        val catalog = loadCatalog()
        val outDir = File(context.getExternalFilesDir(null), "eval").apply { mkdirs() }
        val out = File(outDir, "ondevice-${System.currentTimeMillis()}.jsonl")

        for (file in files) {
            val engine = LiteRtLmEngine(context, file.name).apply { measureMemory = true }
            for ((id, request) in requests) {
                val counting = Counting(engine)
                val agent = ShoppingAgent(counting, catalog)
                val started = System.currentTimeMillis()
                val outcome = runCatching { runBlocking { agent.run(request) } }
                val wall = System.currentTimeMillis() - started
                val json = buildJsonObject {
                    put("model", file.name); put("sizeMb", file.length() / 1_000_000); put("req", id); put("request", request)
                    put("wallMs", wall); put("calls", counting.calls); put("formatErrors", counting.formatErrors)
                    put("backend", engine.backendName); put("device", android.os.Build.MODEL)
                    put("initMs", engine.lastInitMs); put("pssBeforeKb", engine.pssBeforeKb)
                    put("pssAfterInitKb", engine.pssAfterInitKb); put("peakPssKb", engine.peakPssKb)
                    put("errors", buildJsonArray { counting.errors.forEach { add(JsonPrimitive(it)) } })
                    when (val o = outcome.getOrNull()) {
                        null -> { put("outcome", "CRASH"); put("message", outcome.exceptionOrNull()?.message ?: "") }
                        is ShoppingAgent.Outcome.Rejected -> { put("outcome", "REJECTED"); put("message", o.message) }
                    is ShoppingAgent.Outcome.Reply -> { put("outcome", "REPLY"); put("message", o.message) }
                        is ShoppingAgent.Outcome.Recommended -> {
                            put("outcome", o.source.name); put("total", o.estimatedTotal); put("dropped", o.dropped.size)
                            put("items", buildJsonArray {
                                o.candidates.forEach { c ->
                                    add(buildJsonObject {
                                        put("id", c.productId); put("name", c.name); put("category", c.category)
                                        put("qty", c.quantity); put("price", c.unitPrice); put("reason", c.reason)
                                    })
                                }
                            })
                        }
                    }
                }
                out.appendText(json.toString() + "\n")
                Log.i(TAG, json.toString())
            }
            engine.close()
        }
        Log.i(TAG, "written ${out.absolutePath}")
    }

    companion object { private const val TAG = "OnDeviceEval" }
}
