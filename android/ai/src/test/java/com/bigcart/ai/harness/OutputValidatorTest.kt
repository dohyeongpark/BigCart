package com.bigcart.ai.harness

import com.bigcart.ai.harness.OutputValidator.DropReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputValidatorTest {

    private val catalog = TestCatalog.byId

    @Test fun `카탈로그에 없는 ID는 제거`() {
        val r = OutputValidator.validate(
            listOf(RawCandidate(999, 1, "없는 상품"), RawCandidate(4, 1, "파티용")),
            catalog, budget = null,
        )
        assertEquals(listOf(4L), r.candidates.map { it.productId })
        assertEquals(listOf(OutputValidator.Dropped(999, DropReason.UNKNOWN_PRODUCT)), r.dropped)
    }

    @Test fun `이름과 가격은 카탈로그 값으로 덮어쓴다`() {
        val r = OutputValidator.validate(listOf(RawCandidate(3, 2, "캠핑 고기")), catalog, null)
        val c = r.candidates.single()
        assertEquals("미국산 삼겹살 2kg", c.name)
        assertEquals(32_900, c.unitPrice)
        assertEquals("정육", c.category)
        assertEquals(2, c.quantity)
    }

    @Test fun `사진 주소는 카탈로그 값을 그대로 붙인다`() {
        val withImage = catalog + (3L to catalog.getValue(3).copy(imageUrl = "https://img.example/3.jpg"))
        val r = OutputValidator.validate(listOf(RawCandidate(3, 1, ""), RawCandidate(4, 1, "")), withImage, null)
        assertEquals("https://img.example/3.jpg", r.candidates[0].imageUrl)
        assertEquals(null, r.candidates[1].imageUrl)
    }

    @Test fun `이유에 섞인 모델 금액은 지운다`() {
        val r = OutputValidator.validate(listOf(RawCandidate(4, 1, "단돈 5,000원 파티용 치킨")), catalog, null)
        val reason = r.candidates.single().reason
        assertFalse(reason.contains("원"))
        assertTrue(reason.contains("파티용 치킨"))
    }

    @Test fun `수량이 범위 밖이면 제거`() {
        val r = OutputValidator.validate(
            listOf(RawCandidate(1, 0, ""), RawCandidate(5, -3, ""), RawCandidate(6, OutputValidator.MAX_QUANTITY + 1, ""), RawCandidate(10, 1, "")),
            catalog, null,
        )
        assertEquals(listOf(10L), r.candidates.map { it.productId })
        assertEquals(3, r.dropped.count { it.reason == DropReason.INVALID_QUANTITY })
    }

    @Test fun `중복 상품은 첫 후보에 수량을 합친다`() {
        val r = OutputValidator.validate(
            listOf(RawCandidate(5, 1, "아침"), RawCandidate(6, 1, ""), RawCandidate(5, 2, "또")),
            catalog, null,
        )
        assertEquals(listOf(5L, 6L), r.candidates.map { it.productId })
        assertEquals(3, r.candidates.first().quantity)
        assertEquals("아침", r.candidates.first().reason)
    }

    @Test fun `예산 초과 시 마지막 후보부터 제거`() {
        // 9,990 + 32,900 + 7,990 + 12,900 = 63,780 → 예산 50,000
        val raw = listOf(RawCandidate(1, 1, ""), RawCandidate(3, 1, ""), RawCandidate(4, 1, ""), RawCandidate(9, 1, ""))
        val r = OutputValidator.validate(raw, catalog, budget = 50_000)
        assertEquals(listOf(1L, 3L), r.candidates.map { it.productId }) // 50,780 도 초과라 4번도 빠짐
        assertEquals(listOf(9L, 4L), r.dropped.map { it.productId })
        assertTrue(r.dropped.all { it.reason == DropReason.OVER_BUDGET })
        assertTrue(r.estimatedTotal <= 50_000)
    }

    @Test fun `예산과 정확히 같으면 유지`() {
        val r = OutputValidator.validate(listOf(RawCandidate(4, 1, ""), RawCandidate(5, 1, "")), catalog, budget = 7_990 + 5_990)
        assertEquals(2, r.candidates.size)
    }

    @Test fun `수량까지 고려해 예산을 본다`() {
        val r = OutputValidator.validate(listOf(RawCandidate(5, 1, ""), RawCandidate(4, 5, "")), catalog, budget = 30_000)
        assertEquals(listOf(5L), r.candidates.map { it.productId })
    }

    @Test fun `예산이 없으면 금액으로 제거하지 않는다`() {
        val raw = TestCatalog.items.map { RawCandidate(it.id, 1, "") }
        val r = OutputValidator.validate(raw, catalog, budget = null)
        assertEquals(TestCatalog.items.size, r.candidates.size)
    }

    @Test fun `후보 개수 상한`() {
        val bigCatalog = (1L..30L).associateWith { CatalogItem(it, "상품$it", "기타", 100) }
        val r = OutputValidator.validate((1L..30L).map { RawCandidate(it, 1, "") }, bigCatalog, null)
        assertEquals(OutputValidator.MAX_CANDIDATES, r.candidates.size)
        assertEquals((1L..15L).toList(), r.candidates.map { it.productId })
    }

    @Test fun `빈 입력은 빈 결과`() {
        val r = OutputValidator.validate(emptyList(), catalog, 10_000)
        assertTrue(r.candidates.isEmpty())
        assertTrue(r.dropped.isEmpty())
    }
}
