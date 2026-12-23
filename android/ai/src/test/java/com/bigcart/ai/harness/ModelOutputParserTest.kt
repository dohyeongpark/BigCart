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

    @Test fun `이유와 say 를 함께 읽는다`() {
        val sel = ModelOutputParser.parseSelection("""{"pick":[[1,2,"굽기 좋아요"],[3,"1"],5],"say":"고기 위주예요"}""")
        assertEquals(
            listOf(ModelOutputParser.Pick(1, 2, "굽기 좋아요"), ModelOutputParser.Pick(3, 1), ModelOutputParser.Pick(5, 1)),
            sel.picks,
        )
        assertEquals("고기 위주예요", sel.say)
    }

    @Test fun `객체 형식 pick 도 읽는다`() {
        val short = ModelOutputParser.parseSelection("""{"pick":[[2,"굽기 좋아요"],[5,"넉넉해요",3],[7]],"say":"골랐어요."}""")
        assertEquals(
            listOf(ModelOutputParser.Pick(2, 1, "굽기 좋아요"), ModelOutputParser.Pick(5, 3, "넉넉해요"), ModelOutputParser.Pick(7, 1, null)),
            short.picks,
        )
        val sel = ModelOutputParser.parseSelection("""{"pick":[{"n":2,"q":1,"why":"아침용"}]}""")
        assertEquals(listOf(ModelOutputParser.Pick(2, 1, "아침용")), sel.picks)
    }

    // ---- 에뮬레이터의 실제 Gemma 4 E2B 가 낸 깨진 답(2026-12-22) ----

    @Test fun `괄호가 빠진 선택도 번호와 이유를 살린다`() {
        val s = ModelOutputParser.parseSelection("""{"pick":[[1,12,"뜨끈한 라면으로 추위를 녹일 수 있어요."],"say":"추운 날 뜨끈한 라면으로 선택했습니다."]}""")
        assertEquals(listOf(1), s.picks.map { it.number })
        assertEquals("낱개 수를 베낀 수량은 믿지 않는다", 1, s.picks.single().quantity)
        assertEquals("뜨끈한 라면으로 추위를 녹일 수 있어요.", s.picks.single().reason)
        assertEquals("추운 날 뜨끈한 라면으로 선택했습니다.", s.say)
    }

    @Test fun `따옴표가 빠진 선택도 살린다`() {
        val s = ModelOutputParser.parseSelection("""{"pick":[[8,1,"기분 전환용 아이스크림"],["9,1,"스틱바"],["10,1,"스틱바"]], "say":"단 음식으로 골랐습니다."}""")
        assertEquals(listOf(8, 9, 10), s.picks.map { it.number })
        assertEquals(listOf("기분 전환용 아이스크림", "스틱바", "스틱바"), s.picks.map { it.reason })
    }

    @Test fun `객체로 쓴 선택은 수량을 q 로만 받는다`() {
        val s = ModelOutputParser.parseSelection("""{"pick":[{"n":2,"why":"굽기 좋아요"},{"n":5,"q":3,"why":"넉넉하게"}],"say":""}""")
        assertEquals(listOf(2 to 1, 5 to 3), s.picks.map { it.number to it.quantity })
        val broken = ModelOutputParser.parseSelection("""{"pick":[{"n":2,"why":"굽기 좋아요"},{"n":5,"q":3,"why":"넉넉하게"],"say":"골랐어요."}""")
        assertEquals(listOf(2 to 1, 5 to 3), broken.picks.map { it.number to it.quantity })
    }

    @Test fun `find 라고 쓴 의도는 질문으로 읽는다`() {
        assertEquals(ModelOutputParser.Intent.QUESTION, ModelOutputParser.parseUnderstanding("""{"intent":"find","want":"라면","find":["라면"],"not":[],"say":""}""").intent)
    }
}
