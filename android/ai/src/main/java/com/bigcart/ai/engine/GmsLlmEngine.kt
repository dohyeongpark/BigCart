package com.bigcart.ai.engine

import android.util.Log
import com.bigcart.ai.BuildConfig
import com.bigcart.ai.harness.LlmEngine
import com.bigcart.ai.harness.PromptBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SSAFY GMS 게이트웨이(OpenAI 호환 Chat Completions)로 GPT mini 를 부르는 엔진.
 * 하네스(입력 가드 → RAG → 도구 호출 → 출력 검증 → 폴백)는 그대로 두고 모델 호출만 바꾼다.
 *
 * - 설정은 android/local.properties (커밋 안 됨):
 *     bigcart.gmsApiKey=발급받은 GMS 키
 *     bigcart.gmsModel=gpt-5.4-nano        (선택)
 *     bigcart.gmsUrl=https://gms.ssafy.io/gmsapi/api.openai.com/v1/chat/completions   (선택)
 *   키가 비어 있으면 isAvailable() 이 false 라서 하네스가 규칙 기반으로 동작한다.
 * - 보내는 값: 프롬프트(요청 문장 + 조건 + 카탈로그 후보 목록)뿐. 주문 이력·회원 정보는 보내지 않는다.
 * - 앱 JWT 가 섞이지 않도록 NetworkModule 의 OkHttpClient(AuthInterceptor 포함)를 쓰지 않고 따로 만든다.
 * - 비행기 모드 등으로 호출이 실패하면 예외 → 하네스가 규칙 기반 추천으로 대체한다.
 *
 * TODO(GMS): 엔드포인트·모델명은 SSAFY GMS 안내 문서 값으로 확인한다.
 * TODO(보안): 키가 APK 에 들어가므로 배포용이면 서버 경유(B-서버)로 옮긴다. 엔진 URL 만 바꾸면 된다.
 */
@Singleton
class GmsLlmEngine internal constructor(
    private val apiKey: String,
    private val model: String,
    private val url: String,
    clientFactory: () -> OkHttpClient,
) : LlmEngine {

    @Inject
    constructor() : this(
        apiKey = BuildConfig.GMS_API_KEY,
        model = BuildConfig.GMS_MODEL,
        url = BuildConfig.GMS_URL,
        clientFactory = {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        },
    )

    /** 처음 호출할 때 만든다(JVM 단위 테스트에서 OkHttp 플랫폼 초기화를 피함). */
    private val client by lazy(clientFactory)

    private val configured: Boolean get() = apiKey.isNotBlank() && model.isNotBlank() && url.isNotBlank()

    /** 키가 있으면 대화가 기기 밖(GMS)으로 나간다. 키가 없으면 규칙 기반이라 기기 안에서 끝난다. */
    override val runsOnDevice: Boolean get() = !configured

    override suspend fun isAvailable(): Boolean = configured

    override suspend fun generate(prompt: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .post(requestBody(model, prompt).toRequestBody(JSON_MEDIA))
            .build()
        val started = System.currentTimeMillis()
        client.newCall(request).execute().use { res ->
            val body = res.body?.string().orEmpty()
            // 디버그 빌드에서만 상태 코드·소요 시간만 남긴다(키·프롬프트·응답 본문은 남기지 않음).
            if (BuildConfig.DEBUG) Log.d(TAG, "GMS $model HTTP ${res.code} ${System.currentTimeMillis() - started}ms")
            // 오류 본문에 키가 섞일 일은 없지만, 로그·예외 메시지에는 상태 코드만 남긴다.
            if (!res.isSuccessful) throw IOException("GMS 호출 실패: HTTP ${res.code}")
            parseContent(body) ?: throw IOException("GMS 응답에 content 없음")
        }
    }

    companion object {
        private const val TAG = "GmsLlmEngine"
        private val JSON_MEDIA = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * PromptBuilder 가 만든 프롬프트를 system(도구 규칙) + user(조건·후보·요청) 로 나눠 보낸다.
         * temperature·max_tokens 는 모델마다 허용 값이 달라(gpt-5 계열은 temperature 고정) 넣지 않는다.
         */
        internal fun requestBody(model: String, prompt: String): String {
            val system = PromptBuilder.SYSTEM
            val user = if (prompt.startsWith(system)) prompt.removePrefix(system).trimStart() else prompt
            return buildJsonObject {
                put("model", model)
                put("messages", buildJsonArray {
                    add(buildJsonObject { put("role", "system"); put("content", system) })
                    add(buildJsonObject { put("role", "user"); put("content", user) })
                })
            }.toString()
        }

        /** choices[0].message.content. 형식이 다르면 null(하네스가 형식 오류로 처리). */
        internal fun parseContent(body: String): String? = runCatching {
            val choices = json.parseToJsonElement(body).jsonObject["choices"] as? JsonArray
            choices?.firstOrNull()?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
    }
}
