package com.bigcart.ai.engine

import com.bigcart.ai.harness.PromptBuilder
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GmsLlmEngineTest {

    @Test
    fun `프롬프트를 system 규칙과 user 본문으로 나눈다`() {
        val prompt = PromptBuilder.SYSTEM + "\n\n[요청] 캠핑 장보기"
        val body = Json.parseToJsonElement(GmsLlmEngine.requestBody("gpt-4.1-mini", prompt)).jsonObject
        assertEquals("gpt-4.1-mini", body["model"]!!.jsonPrimitive.content)
        val messages = body["messages"]!!.jsonArray
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals(PromptBuilder.SYSTEM, messages[0].jsonObject["content"]!!.jsonPrimitive.content)
        assertEquals("[요청] 캠핑 장보기", messages[1].jsonObject["content"]!!.jsonPrimitive.content)
    }

    @Test
    fun `choices 0 message content 를 꺼낸다`() {
        val res = """{"id":"x","choices":[{"index":0,"message":{"role":"assistant","content":"{\"tool\":\"finish\",\"args\":{}}"}}]}"""
        assertEquals("""{"tool":"finish","args":{}}""", GmsLlmEngine.parseContent(res))
    }

    @Test
    fun `형식이 다른 응답은 null`() {
        assertNull(GmsLlmEngine.parseContent("""{"error":{"message":"bad"}}"""))
        assertNull(GmsLlmEngine.parseContent("not json"))
        assertNull(GmsLlmEngine.parseContent("""{"choices":[]}"""))
    }

    @Test
    fun `키가 없으면 사용 불가이고 기기 안 처리로 본다`() = runTest {
        val engine = GmsLlmEngine("", "gpt-4.1-mini", "https://example.invalid/") { error("호출 안 함") }
        assertFalse(engine.isAvailable())
        assertTrue(engine.runsOnDevice)
    }

    @Test
    fun `키가 있으면 사용 가능이고 기기 밖 처리로 본다`() = runTest {
        val engine = GmsLlmEngine("test-key", "gpt-4.1-mini", "https://example.invalid/") { error("호출 안 함") }
        assertTrue(engine.isAvailable())
        assertFalse(engine.runsOnDevice)
    }
}
