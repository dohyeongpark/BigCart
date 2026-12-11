package com.bigcart.ai.engine

import android.content.Context
import com.bigcart.ai.harness.LlmEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gemma 1B int4 온디바이스 엔진 자리. 모델 파일은 APK 에 넣지 않고 기기에 따로 둔다.
 *   adb push gemma.task /data/local/tmp/llm/gemma.task
 *
 * TODO(A01): ai/build.gradle.kts 의 tasks-genai 의존성 주석을 풀고 아래 TODO 를 채운다.
 *   val options = LlmInference.LlmInferenceOptions.builder().setModelPath(modelFile.path).setMaxTokens(512).build()
 *   llm = LlmInference.createFromOptions(context, options)
 *   llm.generateResponse(prompt)
 * 그 전까지 isAvailable() 은 false 를 돌려 하네스가 규칙 기반으로 동작한다.
 */
@Singleton
class MediaPipeLlmEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : LlmEngine {

    private val modelFile: File
        get() = File(MODEL_DIR, MODEL_NAME).takeIf { it.exists() } ?: File(context.filesDir, MODEL_NAME)

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        IMPLEMENTED && modelFile.exists()
    }

    override suspend fun generate(prompt: String): String = withContext(Dispatchers.Default) {
        // TODO(A01): MediaPipe LlmInference 호출로 교체
        error("MediaPipe 엔진이 아직 연결되지 않았어요")
    }

    companion object {
        const val MODEL_DIR = "/data/local/tmp/llm"
        const val MODEL_NAME = "gemma.task"
        /** 실제 추론 코드를 넣으면 true 로 바꾼다. */
        private const val IMPLEMENTED = false
    }
}
