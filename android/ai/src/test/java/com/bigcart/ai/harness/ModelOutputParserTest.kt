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

    @Test fun `이유와 say 를 함께 읽는다`() {
        val sel = ModelOutputParser.parseSelection("""{"pick":[[1,2,"굽기 좋아요"],[3,"1"],5],"say":"고기 위주예요"}""")
        assertEquals(
            listOf(ModelOutputParser.Pick(1, 2, "굽기 좋아요"), ModelOutputParser.Pick(3, 1), ModelOutputParser.Pick(5, 1)),
            sel.picks,
        )
        assertEquals("고기 위주예요", sel.say)
    }

    @Test fun `객체 형식 pick 도 읽는다`() {
        val sel = ModelOutputParser.parseSelection("""{"pick":[{"n":2,"q":1,"why":"아침용"}]}""")
        assertEquals(listOf(ModelOutputParser.Pick(2, 1, "아침용")), sel.picks)
    }
}
