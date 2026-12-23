package com.bigcart.shopper

import com.bigcart.shopper.receipt.OcrFragment
import com.bigcart.shopper.receipt.OcrRow
import com.bigcart.shopper.receipt.OrderLineInput
import com.bigcart.shopper.receipt.ReceiptMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A03 기기 영수증 대조 규칙(명세 4장 A03 ③-3·5). ML Kit 없이 글자 조각만으로 검증한다. */
class ReceiptMatcherTest {
    private fun frag(text: String, x: Int, y: Int, h: Int = 30) = OcrFragment(text, x, y, x + 150, y + h)

    private val eggs = OrderLineInput(1, "무항생제 특란 30구", 1, 9_490)
    private val yogurt = OrderLineInput(2, "그릭요거트 1kg", 1, 7_980)
    private val milk = OrderLineInput(3, "우유 2.3L × 2", 1, 7_980)

    // ---------------- 줄 묶기 ----------------

    @Test fun `세로 중심이 가까운 조각은 왼쪽부터 한 줄로 잇는다`() {
        val rows = ReceiptMatcher.groupRows(
            listOf(frag("9,490", 400, 102), frag("특란30구", 0, 100), frag("1", 300, 98), frag("합계", 0, 160)),
        )
        assertEquals(listOf("특란30구 1 9,490", "합계"), rows.map { it.text })
    }

    @Test fun `빈 조각은 버린다`() {
        assertEquals(emptyList<OcrRow>(), ReceiptMatcher.groupRows(listOf(frag("  ", 0, 0))))
    }

    @Test fun `이어 찍은 사진의 겹친 첫 줄은 한 번만 남긴다`() {
        val p1 = listOf(OcrRow("A 1 1,000", 0, 10), OcrRow("B 1 2,000", 20, 30))
        val p2 = listOf(OcrRow("B 1 2,000", 0, 10), OcrRow("C 1 3,000", 20, 30))
        val out = ReceiptMatcher.dropOverlap(listOf(p1, p2))
        assertEquals(listOf("C 1 3,000"), out[1].map { it.text })
        assertEquals(p1, out[0])
    }

    // ---------------- 한 줄 읽기 ----------------

    @Test fun `상품코드와 단가를 빼고 이름 수량 금액을 읽는다`() {
        val p = ReceiptMatcher.parse("123456 우유 2.3L 3,990 2 7,980")
        assertEquals("우유 2.3L", p.name)
        assertEquals(2, p.quantity)
        assertEquals(7_980, p.amount)
    }

    @Test fun `수량이 없는 줄은 수량을 null 로 둔다`() {
        val p = ReceiptMatcher.parse("바나나 5,990원")
        assertEquals("바나나", p.name)
        assertNull(p.quantity)
        assertEquals(5_990, p.amount)
    }

    @Test fun `쉼표 없는 6자리 이상 숫자는 금액이 아니라 상품코드로 본다`() {
        val p = ReceiptMatcher.parse("회원번호 1234567")
        assertNull(p.amount)
        assertEquals(7_980, ReceiptMatcher.parse("우유 7980").amount)
    }

    @Test fun `합계 줄은 찾고 부가세 줄은 합계로 보지 않는다`() {
        assertTrue(ReceiptMatcher.isTotalRow("합 계 25,450"))
        assertTrue(ReceiptMatcher.isTotalRow("결제금액 25,450"))
        assertFalse(ReceiptMatcher.isTotalRow("부가세 과세 합계 2,313"))
        assertFalse(ReceiptMatcher.isTotalRow("우유 1 7,980"))
    }

    // ---------------- 이름 유사도 ----------------

    @Test fun `공백 기호를 지운 뒤 한쪽이 다른 쪽을 포함하면 같은 품목이다`() {
        assertEquals(1.0, ReceiptMatcher.similarity("우유 2.3L × 2", "우유 2.3L"), 0.0)
        assertEquals(1.0, ReceiptMatcher.similarity("무항생제 특란 30구", "무항생제특란30구"), 0.0)
    }

    @Test fun `다른 품목은 기준보다 낮다`() {
        assertTrue(ReceiptMatcher.similarity("그릭요거트 1kg", "미국산 삼겹살 2kg") < ReceiptMatcher.NAME_THRESHOLD)
        assertEquals(0.0, ReceiptMatcher.similarity("우", "우유"), 0.0)
    }

    @Test fun `줄여 찍은 이름도 글자 묶음이 많이 겹치면 같은 품목이다`() {
        assertTrue(ReceiptMatcher.similarity("노르웨이 생연어 필렛 1kg", "노르웨이생연어필렛") >= ReceiptMatcher.NAME_THRESHOLD)
        assertTrue(ReceiptMatcher.similarity("커클랜드 시그니처 키친타올", "커클랜드 키친타올 12롤") >= ReceiptMatcher.NAME_THRESHOLD)
    }

    // ---------------- 대조 ----------------

    private val page1 = listOf(
        frag("코스트코 대구점", 0, 20), frag("회원번호 1234567", 0, 70),
        frag("112233 무항생제 특란30구", 0, 120), frag("1", 300, 120), frag("9,490", 400, 120),
        frag("445566 그릭요거트 1KG", 0, 170), frag("1", 300, 170), frag("7,980", 400, 170),
    )
    private val page2 = listOf(
        frag("445566 그릭요거트 1KG 1 7,980", 0, 10),
        frag("778899 우유 2.3L 2 7,980", 0, 60),
        frag("합계 25,450", 0, 110),
        frag("카드번호 1234-****-****", 0, 160),
    )

    @Test fun `이름이 맞고 수량이 같으면 일치, 수량이 다르면 불일치로 본다`() {
        val m = ReceiptMatcher.match(listOf(page1, page2), listOf(eggs, yogurt, milk))
        assertEquals(listOf(true, true, false), m.lines.map { it.matched })
        assertEquals(listOf(true, true, true), m.lines.map { it.found })
        assertEquals(2, m.lines[2].recognizedQuantity)
        assertEquals(2, m.matchedCount)
        assertEquals(25_450, m.recognizedTotal)
    }

    @Test fun `영수증에 없는 품목은 못 찾음으로 남고 금액은 null`() {
        val salmon = OrderLineInput(9, "노르웨이 생연어 필렛 1kg", 1, 32_900)
        val m = ReceiptMatcher.match(listOf(page1, page2), listOf(eggs, salmon))
        val s = m.lines.single { it.orderItemId == 9L }
        assertFalse(s.found)
        assertFalse(s.matched)
        assertNull(s.recognizedAmount)
    }

    @Test fun `한 영수증 줄은 한 품목에만 쓴다`() {
        val twin = OrderLineInput(4, "그릭요거트 1kg", 1, 7_980)
        val m = ReceiptMatcher.match(listOf(page1), listOf(yogurt, twin))
        assertEquals(1, m.lines.count { it.found })
    }

    @Test fun `같은 상품이 두 줄로 찍히면 주문 수량까지 더한다`() {
        val rows = listOf(frag("그릭요거트 1KG 1 7,980", 0, 20), frag("그릭요거트 1KG 1 7,980", 0, 70), frag("합계 15,960", 0, 120))
        val two = ReceiptMatcher.match(listOf(rows), listOf(yogurt.copy(quantity = 2))).lines.single()
        assertTrue(two.matched)
        assertEquals(2, two.recognizedQuantity)
        assertEquals(15_960, two.recognizedAmount)

        val three = ReceiptMatcher.match(listOf(rows), listOf(yogurt.copy(quantity = 3))).lines.single()
        assertFalse("세 개 주문이면 두 줄을 더해도 모자란다", three.matched)
        assertEquals(2, three.recognizedQuantity)
    }

    @Test fun `합계 줄이 없으면 합계는 null`() {
        val m = ReceiptMatcher.match(listOf(page1), listOf(eggs, yogurt))
        assertNull(m.recognizedTotal)
        assertEquals(2, m.matchedCount)
    }

    @Test fun `글자를 하나도 못 읽으면 모든 품목이 못 찾음이고 합계도 없다`() {
        val m = ReceiptMatcher.match(emptyList(), listOf(eggs, yogurt))
        assertTrue(m.lines.none { it.found })
        assertNull(m.recognizedTotal)
    }
}
