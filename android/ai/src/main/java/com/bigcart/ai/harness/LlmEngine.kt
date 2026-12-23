package com.bigcart.ai.harness

/** LLM 추상화. 온디바이스(LiteRT-LM) 구현과 테스트용 가짜를 바꿔 끼운다. */
interface LlmEngine {
    /** 모델 파일이 있고 로드 가능한지. false 면 하네스가 바로 규칙 기반으로 간다. */
    suspend fun isAvailable(): Boolean

    /** 시스템 지시 + 사용자 메시지로 한 번 생성. 메인 스레드에서 부르지 않는다. */
    suspend fun generate(system: String, user: String): String

    /** 기다리는 시간을 줄이려고 모델과 시스템 지시([system])를 미리 읽어 둔다. 실패해도 예외를 내지 않는다. */
    suspend fun prepare(system: String) = Unit
}

/** 모델이 없을 때 쓰는 엔진. 항상 규칙 기반으로 떨어진다. */
object NoModelEngine : LlmEngine {
    override suspend fun isAvailable() = false
    override suspend fun generate(system: String, user: String): String = error("모델 없음")
}
