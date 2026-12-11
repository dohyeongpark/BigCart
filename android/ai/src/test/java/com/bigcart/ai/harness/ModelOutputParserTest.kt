package com.bigcart.ai.harness

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelOutputParserTest {

    @Test fun `searchProducts 파싱`() {
        val call = ModelOutputParser.parse("""{"tool":"searchProducts","args":{"query":"삼겹살","category":"정육","maxPrice":40000}}""")
        assertEquals(ToolCall.SearchProducts("삼겹살", "정육", 40000), call)
    }

    @Test fun `빈 카테고리와 null 가격`() {
        val call = ModelOutputParser.parse("""{"tool":"searchProducts","args":{"query":"과일","category":"","maxPrice":null}}""")
        assertEquals(ToolCall.SearchProducts("과일", null, null), call)
    }

    @Test fun `앞뒤 잡담과 코드펜스가 있어도 파싱`() {
        val call = ModelOutputParser.parse("알겠어요!\n```json\n{\"tool\":\"addCandidate\",\"args\":{\"productId\":3,\"qty\":2,\"reason\":\"캠핑 {고기}\"}}\n```")
        assertEquals(ToolCall.AddCandidate(3, 2, "캠핑 {고기}"), call)
    }

    @Test fun `finish 파싱`() = assertEquals(ToolCall.Finish, ModelOutputParser.parse("""{"tool":"finish","args":{}}"""))

    @Test(expected = ModelFormatException::class)
    fun `JSON 없으면 형식 오류`() { ModelOutputParser.parse("삼겹살을 추천합니다") }

    @Test(expected = ModelFormatException::class)
    fun `닫히지 않은 JSON은 형식 오류`() { ModelOutputParser.parse("""{"tool":"finish" """) }

    @Test(expected = ModelFormatException::class)
    fun `모르는 도구는 형식 오류`() { ModelOutputParser.parse("""{"tool":"placeOrder","args":{}}""") }

    @Test(expected = ModelFormatException::class)
    fun `productId 없으면 형식 오류`() { ModelOutputParser.parse("""{"tool":"addCandidate","args":{"qty":1}}""") }
}
