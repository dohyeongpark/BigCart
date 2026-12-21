package com.bigcart.ai.harness

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelOutputParserTest {
    @Test fun `번호와 수량 쌍`() =
        assertEquals(listOf(1 to 2, 4 to 1), ModelOutputParser.parsePick("""{"pick":[[1,2],[4,1]],"memo":"아침"}"""))

    @Test fun `번호만 있으면 수량 1`() = assertEquals(listOf(3 to 1, 5 to 1), ModelOutputParser.parsePick("""{"pick":[3,5]}"""))

    @Test fun `앞뒤 잡담과 펜스는 무시`() =
        assertEquals(listOf(2 to 1), ModelOutputParser.parsePick("네, 고를게요.\n```json\n{\"pick\":[[2]]}\n```"))

    @Test fun `깨진 첫 객체 다음의 올바른 객체를 읽는다`() =
        assertEquals(listOf(7 to 3), ModelOutputParser.parsePick("""{pick: [[ } 그리고 {"pick":[[7,3]]}"""))

    @Test(expected = ModelFormatException::class) fun `JSON 없음은 형식 오류`() { ModelOutputParser.parsePick("삼겹살이 좋아요") }

    @Test(expected = ModelFormatException::class) fun `pick 없음은 형식 오류`() { ModelOutputParser.parsePick("""{"tool":"finish"}""") }

    @Test fun `계획 파싱`() = assertEquals(
        listOf("정육", "채소") to listOf("삼겹살"),
        ModelOutputParser.parsePlan("""{"slots":["정육"," 채소 "],"q":["삼겹살",""]}"""),
    )

    @Test(expected = ModelFormatException::class) fun `빈 계획은 형식 오류`() { ModelOutputParser.parsePlan("""{"slots":[],"q":[]}""") }
}
