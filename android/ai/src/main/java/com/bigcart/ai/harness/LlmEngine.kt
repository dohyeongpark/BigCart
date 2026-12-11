package com.bigcart.ai.harness

/** 온디바이스 LLM 추상화. MediaPipe/LiteRT-LM 구현과 테스트용 가짜를 바꿔 끼운다. */
interface LlmEngine {
    /** 모델 파일이 있고 로드 가능한지. false 면 하네스가 바로 규칙 기반으로 간다. */
    suspend fun isAvailable(): Boolean

    /** 프롬프트 한 번 생성. 메인 스레드에서 부르지 않는다. */
    suspend fun generate(prompt: String): String
}

/** 모델이 없을 때 쓰는 엔진. 항상 규칙 기반으로 떨어진다. */
object NoModelEngine : LlmEngine {
    override suspend fun isAvailable() = false
    override suspend fun generate(prompt: String): String = error("모델 없음")
}
