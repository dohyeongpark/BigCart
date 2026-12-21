package com.bigcart.ai.harness

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 모델 파일이 없는 폰(규칙 기반만 동작)에서 원하는 답이 안 나오던 대화(2026-12-21 점검, SCRUM-18·19).
 * 서버 카탈로그 v7 로 돌린다.
 */
class ConversationScenarioTest {

    private fun agent() = ShoppingAgent(NoModelEngine, ServerCatalog.items)
    private suspend fun ShoppingAgent.rec(text: String) = run(text) as ShoppingAgent.Outcome.Recommended

    @Test fun `요리 재료 요청은 그 요리 재료로 채운다`() = runTest {
        val out = agent().rec("김치찌개 재료")
        assertTrue(out.notices.isEmpty())
        val cats = out.candidates.map { ServerCatalog.byId.getValue(it.productId).category }.toSet()
        assertTrue("김치·두부 $cats", "두부·반찬" in cats)
        assertTrue("돼지고기 $cats", "정육" in cats)
        assertTrue(out.candidates.all { it.reason.startsWith("김치찌개") })
    }

    @Test fun `끼니 요청은 0개로 끝나지 않고, 저녁은 없는 상품으로 안내하지 않는다`() = runTest {
        val out = agent().rec("오늘 저녁 뭐 먹지")
        assertTrue(out.notices.isEmpty())
        assertEquals(ShoppingAgent.VISIBLE_COUNT, out.candidates.size)
    }

    @Test fun `끼니 추천 뒤 고기 말고 다른 거 - 고기를 빼고 다시 고른다`() = runTest {
        val a = agent()
        a.rec("오늘 저녁 뭐 먹지")
        val out = a.rec("고기 말고 다른 거")
        assertTrue(out.candidates.isNotEmpty())
        assertTrue(out.candidates.none { ServerCatalog.byId.getValue(it.productId).category == "정육" })
    }

    @Test fun `매장에 없는 상품은 대신 찾은 칸으로 고르고 그렇게 안내한다`() = runTest {
        val out = agent().rec("삼겹살 추천해줘")
        assertEquals(listOf("삼겹살은 매장 상품에 없어서 돼지고기로 골랐어요"), out.notices)
        assertTrue(out.candidates.isNotEmpty())
        assertTrue(out.candidates.all { ServerCatalog.byId.getValue(it.productId).category == "정육" })
    }

    @Test fun `동사·일반 단어는 없는 상품으로 안내하지 않는다`() = runTest {
        listOf("스테이크 굽고 싶어", "1인 가구 장보기", "손님 초대 10만원", "파스타 만들 재료", "요리 못하는데 간단히 해먹을 거").forEach {
            val out = agent().rec(it)
            assertTrue("$it → ${out.notices}", out.notices.isEmpty())
            assertTrue("$it → 0개", out.candidates.isNotEmpty())
        }
    }

    @Test fun `먹을 같은 일반 단어 조각으로 엉뚱한 상품을 찾지 않는다`() = runTest {
        val out = agent().rec("혼자 먹을 간편식 3만원")
        assertTrue(out.candidates.isNotEmpty())
        assertTrue(out.candidates.none { it.name.contains("샘물") })
    }

    @Test fun `예산이 빠듯하면 비싼 것 하나보다 싼 것 여러 개를 담는다`() = runTest {
        val out = agent().rec("혼자 먹을 간편식 3만원")
        assertTrue("${out.candidates.size}개", out.candidates.size >= 2)
        assertTrue(out.estimatedTotal <= 30_000)
    }

    @Test fun `어울림·먹고 싶다 요청은 거절하지 않는다`() = runTest {
        listOf("와인이랑 어울리는 거", "치킨 먹고 싶다").forEach {
            val out = agent().run(it)
            assertTrue("$it 거절됨", out is ShoppingAgent.Outcome.Recommended)
        }
    }

    @Test fun `치킨 요청에 치킨스톡을 고르지 않는다`() = runTest {
        val out = agent().rec("치킨 먹고 싶다")
        assertTrue(out.candidates.isNotEmpty())
        assertTrue(out.candidates.none { it.name.contains("스톡") })
    }

    @Test fun `파스타 재료는 면·소스·올리브유까지 채운다`() = runTest {
        val out = agent().rec("파스타 만들 재료")
        val cats = out.candidates.map { ServerCatalog.byId.getValue(it.productId).category }.toSet()
        assertTrue("$cats", "오일" in cats && "소스·조미료" in cats)
    }

    @Test fun `답변용 고른 기준은 실제로 고른 슬롯만 최대 3개`() = runTest {
        val out = agent().rec("2박3일 캠핑 고기 위주로 10만원")
        assertTrue(out.basis.size in 2..3)
        assertEquals("고기", out.basis.first())
    }

    // ---- 사용자 제보(12-21): "김" → 김치, "딸기 같은 것을 추천해줘" → 결과 없음 ----

    @Test fun `한 글자 상품명은 낱말 끝이 맞을 때만 - 김으로 김치를 찾지 않는다`() = runTest {
        val out = agent().rec("김 있어?")
        assertTrue(out.candidates.none { it.name.contains("김치") })
        assertEquals(listOf("김은 매장 상품에 없어요"), out.notices)
        val gul = agent().rec("굴")
        assertTrue(gul.candidates.isNotEmpty())
        assertTrue(gul.candidates.none { it.name.contains("굴소스") })
    }

    @Test fun `상품 이름만 입력해도 거절하지 않는다`() = runTest {
        listOf("김치", "새우", "만두", "고등어", "포도", "꿀", "배").forEach {
            val out = agent().run(it)
            assertTrue("$it 거절됨", out is ShoppingAgent.Outcome.Recommended)
            assertTrue("$it 0개", (out as ShoppingAgent.Outcome.Recommended).candidates.isNotEmpty())
        }
        // 매장에 없는 흔한 상품도 거절 대신 "없어요" 안내
        val beer = agent().run("맥주")
        assertTrue(beer is ShoppingAgent.Outcome.Recommended)
        assertEquals(listOf("맥주는 매장 상품에 없어요"), (beer as ShoppingAgent.Outcome.Recommended).notices)
    }

    @Test fun `X 같은 거 - X 상품을 먼저, 같은 카테고리로 넓힌다`() = runTest {
        val out = agent().rec("딸기 같은 것을 추천해줘")
        assertTrue(out.candidates.size >= 3)
        assertTrue("딸기 먼저 ${out.candidates.map { it.name }}", out.candidates.first().name.contains("딸기"))
        val cats = out.candidates.map { ServerCatalog.byId.getValue(it.productId).category }
        assertTrue("다른 과일도 $cats", out.candidates.any { !it.name.contains("딸기") && ServerCatalog.byId.getValue(it.productId).category == "과일" })
    }

    @Test fun `X 랑 비슷한 거 · X 대신 - X 는 빼고 같은 카테고리`() = runTest {
        val out = agent().rec("바나나 대신")
        assertTrue(out.candidates.isNotEmpty())
        assertTrue(out.candidates.none { it.name.contains("바나나") })
        assertTrue(out.candidates.all { ServerCatalog.byId.getValue(it.productId).category == "과일" })
    }

    @Test fun `맛 이름은 재료로 찾는다`() = runTest {
        val out = agent().rec("딸기맛")
        assertTrue(out.notices.isEmpty())
        assertTrue(out.candidates.isNotEmpty() && out.candidates.all { it.name.contains("딸기") })
    }

    @Test fun `받침에 맞는 조사`() {
        assertEquals("돼지고기로", KoreanText.ro("돼지고기"))
        assertEquals("즉석밥으로", KoreanText.ro("즉석밥"))
        assertEquals("해산물로", KoreanText.ro("해산물"))
    }
}
