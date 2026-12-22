package com.bigcart.shopper

import com.bigcart.shopper.receipt.OcrFragment
import com.bigcart.shopper.receipt.OrderLineInput
import com.bigcart.shopper.receipt.ReceiptMatcher
import com.bigcart.shopper.receipt.ReceiptParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 비스듬히 찍은 코스트코 영수증(상품 3개) 읽기. 자료는 ML Kit 이 실제로 내놓은 글자·좌표·기울기이고,
 * 같은 사진을 크기 3가지(원본, 앱이 쓰는 긴 변 1600px, 절반)와 기울기 3가지(그대로, -4도, +5도)로 바꿔 읽었다.
 * 회원번호·카드번호 같은 값은 가상 값으로 바꿨다.
 */
class TiltedReceiptTest {
    private val scans: Map<String, List<OcrFragment>> = buildMap<String, MutableList<OcrFragment>> {
        var current = mutableListOf<OcrFragment>()
        javaClass.getResource("/receipt/costco_tilted.tsv")!!.readText().lines().forEach { line ->
            when {
                line.isBlank() || line.startsWith("# ") -> Unit
                line.startsWith("== ") -> current = mutableListOf<OcrFragment>().also { put(line.drop(3), it) }
                else -> line.split('\t').let { c ->
                    current += OcrFragment(c[0], c[1].toInt(), c[2].toInt(), c[3].toInt(), c[4].toInt(), angle = c[5].toFloat())
                }
            }
        }
    }

    private val order = listOf(
        OrderLineInput(1, "로티세리 치킨", 1, 7_490),
        OrderLineInput(2, "바나나맛 무가당", 1, 8_790),
        OrderLineInput(3, "락토프리 소화 우유", 1, 5_590),
    )

    @Test fun `기울기와 크기가 달라도 상품 3개의 개수 단가 금액을 모두 읽는다`() {
        assertEquals(9, scans.size)
        val expected = listOf(Triple(1, 7_490, 7_490), Triple(1, 8_790, 8_790), Triple(1, 5_590, 5_590))
        scans.forEach { (name, scan) ->
            val m = ReceiptMatcher.match(listOf(scan), order)
            val r = m.receipt!!
            assertEquals("$name ${r.items}", expected, r.items.map { Triple(it.quantity, it.unitPrice, it.amount) })
            assertEquals(name, 21_870, r.total)
            assertEquals(name, 3, r.subtotalCount)
            assertEquals(name, 3, m.matchedCount)
        }
    }

    @Test fun `상품 번호와 회원번호 카드번호는 결과에 나오지 않는다`() {
        scans.forEach { (name, scan) ->
            val text = ReceiptMatcher.match(listOf(scan), order).receipt.toString()
            listOf("1786291", "689687", "658140", "90000000001", "00000000").forEach { assertFalse("$name $it", it in text) }
        }
    }

    @Test fun `기울기 값이 없으면 같은 높이의 조각만 한 줄로 묶는다`() {
        val rows = ReceiptMatcher.groupRows(listOf(OcrFragment("A", 0, 0, 50, 30), OcrFragment("B", 100, 5, 150, 35), OcrFragment("C", 0, 40, 50, 70)))
        assertEquals(listOf("A B", "C"), rows.map { it.text })
    }

    @Test fun `쉼표 뒤가 벌어진 금액을 붙여 읽는다`() {
        assertEquals("1786291 1x 7,490 7,490 T", ReceiptParser.joinSplitNumbers("1786291 1x 7, 490 7 ,490 T"))
        assertEquals("1,234,500", ReceiptParser.joinSplitNumbers("1, 234, 500"))
        assertEquals("2024. 03. 24", ReceiptParser.joinSplitNumbers("2024. 03. 24"))
        assertEquals(7_490, ReceiptParser.parseNumberRow("1786291 1x 7, 490 7, 490 T")!!.unitPrice)
    }

    @Test fun `개수를 놓친 줄은 금액이 단가로 나누어떨어질 때만 개수를 채운다`() {
        assertEquals(2, ReceiptParser.parseNumberRow("656262 13,990 27,980 T")!!.quantity)
        assertNull(ReceiptParser.parseNumberRow("656262 13,990 20,000 T"))
    }

    @Test fun `금액 하나를 놓친 1x 줄은 남은 금액을 단가와 금액으로 읽는다`() {
        val n = ReceiptParser.parseNumberRow("689687 1x 8,790")!!
        assertEquals(Triple(1, 8_790, 8_790), Triple(n.quantity, n.unitPrice, n.amount))
        assertNull(ReceiptParser.parseNumberRow("689687 2x 8,790")!!.unitPrice)
    }
}
