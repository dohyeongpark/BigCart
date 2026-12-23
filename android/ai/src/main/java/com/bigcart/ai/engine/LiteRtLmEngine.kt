package com.bigcart.ai.engine

import android.content.Context
import android.os.Debug
import android.util.Log
import com.bigcart.ai.BuildConfig
import com.bigcart.ai.harness.LlmEngine
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.SamplerConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 온디바이스 LLM 엔진(LiteRT-LM, .litertlm 모델). 대화는 기기 밖으로 나가지 않는다.
 * MediaPipe LLM Inference 는 유지보수 모드라서 후속 런타임인 LiteRT-LM 을 쓴다.
 *
 * 모델 파일은 APK 에 넣지 않는다. 아래 폴더 중 한 곳에 둔다(앞쪽이 우선).
 *   1) 앱 외부 파일 폴더 llm   예: adb push model.litertlm /sdcard/Android/data/com.bigcart.app/files/llm/
 *   2) 앱 내부 파일 폴더 llm   (TODO(A01): 첫 실행 다운로드 구조로 바꿀 때 이 폴더에 받는다)
 *   3) /data/local/tmp/llm
 * 파일 이름은 local.properties 의 bigcart.onDeviceModel(기본 gemma-4-E2B-it.litertlm, 2026-12-21 고정).
 * 이름을 정했으면 그 파일만 쓴다(측정용으로 다른 .litertlm 이 같은 폴더에 있어도 고르지 않는다). 빈 값이면 처음 찾은 .litertlm.
 * 모델이 없으면 isAvailable() 이 false 라서 하네스가 규칙 기반으로 동작한다.
 */
@Singleton
class LiteRtLmEngine internal constructor(
    private val context: Context,
    private val preferredModel: String,
) : LlmEngine {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context, BuildConfig.ONDEVICE_MODEL)

    /** 모델은 한 번에 한 가지만 한다. 미리 읽기 도중에 요청이 오면 끝나고 이어서 답한다. */
    private val mutex = Mutex()
    /**
     * 시스템 지시를 미리 읽어 둔 새 대화. 한 번 쓰고 버린다(앞 요청이 다음 답에 섞이지 않게).
     * 하나만 둔다. 대화를 둘 이상 열어 두면 모델이 오갈 때마다 1초 넘게 걸린다(S23 측정, 2026-12-23).
     */
    private var prepared: Pair<String, Conversation>? = null
    private var engine: Engine? = null
    private var loadFailed = false

    /** 측정용: 마지막 로딩 시간·메모리(PSS, KB). */
    var lastInitMs: Long = 0; private set
    var pssBeforeKb: Int = 0; private set
    var pssAfterInitKb: Int = 0; private set
    var peakPssKb: Int = 0; private set
    /** 메모리 재기는 한 번에 수백 ms 걸려서 측정할 때만 켠다. */
    var measureMemory = false

    val modelFile: File? get() = findModel(context, preferredModel)

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) { !loadFailed && modelFile != null }

    override suspend fun generate(system: String, user: String): String = withContext(Dispatchers.Default) {
        mutex.withLock {
            val e = ensureEngine()
            val started = System.currentTimeMillis()
            // 요청마다 새 대화로 보낸다(하네스가 후보표·조건을 매번 넣는다).
            val ready = prepared?.takeIf { it.first == system }?.second
            if (ready == null) prepared?.second?.close()
            prepared = null
            val text = (ready ?: newConversation(e, system)).use { conv ->
                conv.sendMessage(user).contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
            }
            if (BuildConfig.DEBUG) Log.d(TAG, "generate ${System.currentTimeMillis() - started}ms ready=${ready != null} out=${text.length}자")
            if (measureMemory) peakPssKb = maxOf(peakPssKb, currentPssKb())
            stripThinking(text)
        }
    }

    override suspend fun prepare(system: String) = withContext(Dispatchers.Default) {
        if (!isAvailable()) return@withContext
        mutex.withLock {
            if (prepared?.first == system) return@withLock
            val started = System.currentTimeMillis()
            runCatching { prepared = system to newConversation(ensureEngine(), system) }
                .onSuccess { if (BuildConfig.DEBUG) Log.d(TAG, "prepare ${System.currentTimeMillis() - started}ms") }
                .onFailure { Log.w(TAG, "미리 읽기 실패: ${it.message}") }
        }
    }

    /** 시스템 지시까지 읽어 둔 새 대화. 탐욕적 디코딩으로 형식을 안정시킨다. */
    private fun newConversation(e: Engine, system: String): Conversation = e.createConversation(
        ConversationConfig(
            systemInstruction = Contents.of(system),
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 0),
            prefillPrefaceOnInit = true,
        ),
    )

    /** [mutex] 를 잡고 부른다. */
    private fun ensureEngine(): Engine {
        engine?.let { return it }
        val file = modelFile ?: error("모델 파일 없음")
        if (measureMemory) pssBeforeKb = currentPssKb()
        val started = System.currentTimeMillis()
        try {
            // GPU(OpenCL) 를 먼저 시도하고, 안 되면(에뮬레이터 등) CPU 로 내려간다.
            val e = if (BuildConfig.ONDEVICE_BACKEND == "cpu") newEngine(file, Backend.CPU())
            else runCatching { newEngine(file, Backend.GPU(), speculative = true) }.recoverCatching {
                Log.w(TAG, "보조 모델 없이 다시 시도: ${it.message}")
                newEngine(file, Backend.GPU())
            }.getOrElse {
                Log.w(TAG, "GPU 초기화 실패, CPU 로 전환: ${it.message}")
                newEngine(file, Backend.CPU())
            }
            lastInitMs = System.currentTimeMillis() - started
            if (measureMemory) {
                pssAfterInitKb = currentPssKb()
                peakPssKb = maxOf(peakPssKb, pssAfterInitKb)
            }
            if (BuildConfig.DEBUG) Log.d(TAG, "init ${file.name} $backendName ${lastInitMs}ms")
            engine = e
            return e
        } catch (t: Throwable) {
            // 메모리 부족·형식 오류 등. 다음부터는 바로 규칙 기반으로 간다.
            loadFailed = true
            Log.w(TAG, "모델 로딩 실패: ${t.message}")
            throw t
        }
    }

    /** 측정용: 실제로 쓰인 백엔드(GPU/CPU). */
    var backendName: String = ""; private set

    /** [speculative]: 모델 파일에 든 작은 보조 모델(MTP drafter)이 다음 글자를 미리 짐작해 GPU 에서 글을 더 빨리 쓴다. */
    @OptIn(ExperimentalApi::class)
    private fun newEngine(file: File, backend: Backend, speculative: Boolean = false): Engine {
        ExperimentalFlags.enableSpeculativeDecoding = speculative
        val e = Engine(EngineConfig(file.absolutePath, backend))
        try {
            e.initialize() // 수 초 걸린다. Dispatchers.Default 위에서 부른다.
        } catch (t: Throwable) {
            runCatching { e.close() }
            throw t
        }
        backendName = if (backend is Backend.GPU) "GPU" else "CPU"
        return e
    }

    fun close() {
        prepared?.second?.close()
        prepared = null
        engine?.close()
        engine = null
    }

    companion object {
        private const val TAG = "LiteRtLmEngine"

        fun modelDirs(context: Context): List<File> = listOfNotNull(
            context.getExternalFilesDir("llm"),
            File(context.filesDir, "llm"),
            File("/data/local/tmp/llm"),
        )

        fun findModel(context: Context, preferred: String): File? {
            val dirs = modelDirs(context)
            if (preferred.isNotBlank()) return dirs.map { File(it, preferred) }.firstOrNull { it.canRead() }
            return dirs.flatMap { it.listFiles { f -> f.name.endsWith(".litertlm") && f.canRead() }?.sortedBy { it.name }.orEmpty() }
                .firstOrNull()
        }

        /** Qwen3 처럼 생각 과정을 내는 모델의 생각 블록을 지운다(도구 호출 JSON 만 남김). */
        internal fun stripThinking(text: String): String =
            text.replace(Regex("<think>[\\s\\S]*?</think>"), "").replace("<think>", "").trim()

        private fun currentPssKb(): Int = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss
    }
}
