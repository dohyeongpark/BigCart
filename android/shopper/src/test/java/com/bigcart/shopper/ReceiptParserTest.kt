package com.bigcart.shopper

import com.bigcart.shopper.receipt.OcrPrivacy
import com.bigcart.shopper.receipt.OcrRow
import com.bigcart.shopper.receipt.ReceiptParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/**
 * 영수증 내용 읽기(날짜·시간, 상품·개수·단가·금액, 할인, 합계). 줄 글자는 docs/ocr_test/reciept 예시 사진의
 * 배치를 본떠 손으로 적었다(회원번호·카드번호·사업자번호는 가상 값). 실제 사진의 OCR 결과는 기기에서 따로 측정한다.
 */
class ReceiptParserTest {
    private fun rows(vararg lines: String) = lines.mapIndexed { i, t -> OcrRow(t, i * 40, i * 40 + 30) }
    private fun parse(vararg lines: String) = ReceiptParser.parse(listOf(OcrPrivacy.scrub(rows(*lines))))

    // test1.jpg 배치: 두 줄 품목, Sub-총상품수, 회원번호·만기 줄
    private val costco = arrayOf(
        "(주)코스트코 코리아 상봉점",
        "107-81-63829 대표:조민수",
        "중랑구 망우로 336 T)1899-9900",
        "회 원 번 호: 097200000002 E HA 20",
        "회원 만기일은 2021년11월입니다",
        "## MC ON - 마스터 쿠폰",
        "판매",
        "다목적테이블122",
        "174953 1 44490 44,490 T",
        "딸기 1 박스(1KG)",
        "574199 1 14990 14,990",
        "KS구운 새우칩",
        "833639 1 9390 9,390 T",
        "(Sub-총상품수 : 5) 97850",
        "****지사 쿠폰",
        "KS구운새우칩",
        "015956 1 1000 1,000-",
        "합계 (VAT 포함) 96,850",
        "카드번호 5432-12**-****-3456",
        "승인번호 30012345",
        "2021/05/03 14:27:51",
    )

    @Test fun `두 줄 품목에서 이름 개수 단가 금액을 읽는다`() {
        val r = parse(*costco)
        assertEquals(listOf("다목적테이블122", "딸기 1 박스(1KG)", "KS구운 새우칩"), r.products.map { it.name })
        assertEquals(listOf(1, 1, 1), r.products.map { it.quantity })
        assertEquals(listOf(44_490, 14_990, 9_390), r.products.map { it.unitPrice })
        assertEquals(listOf(44_490, 14_990, 9_390), r.products.map { it.amount })
    }

    @Test fun `쿠폰 줄은 할인으로 읽고 금액은 음수다`() {
        val r = parse(*costco)
        val coupon = r.items.single { it.discount }
        assertEquals("KS구운새우칩", coupon.name)
        assertEquals(-1_000, coupon.amount)
        assertEquals(1_000, r.discountAmount)
    }

    @Test fun `합계 VAT 포함 줄을 합계로 읽고 소계 줄은 품목이 아니다`() {
        val r = parse(*costco)
        assertEquals(96_850, r.total)
        assertEquals(5, r.subtotalCount)
        assertEquals(97_850, r.subtotal)
        assertTrue(r.items.none { "총상품수" in it.name })
    }

    @Test fun `구매 날짜와 시간을 읽고 회원 만기 날짜는 쓰지 않는다`() {
        val r = parse(*costco)
        assertEquals(LocalDate.of(2021, 5, 3), r.date)
        assertEquals(LocalTime.of(14, 27, 51), r.time)
    }

    @Test fun `회원번호 카드번호 승인번호는 분석 결과 어디에도 남지 않는다`() {
        val r = parse(*costco)
        val all = r.items.joinToString { it.name } + r.total + r.subtotal
        listOf("097200000002", "5432", "3456", "30012345").forEach { assertFalse(it, it in all) }
    }

    // test5.jpg 배치: "1x" 개수, CPN 할인, 면세·과세·부가세 다음 합계
    @Test fun `개수에 x 가 붙은 줄과 CPN 할인 줄과 세금 줄을 구분한다`() {
        val r = parse(
            "갓 튀김 어포", "663973 1x 12,790 12,790 T",
            "CPN", "3M 옥수수그물망", "17939 1x 2,800 2,800-T",
            "미니페스츄리20CT", "656262 2x 13,990 27,980 T",
            "면세 12,790", "과세 151,536", "부가세 15,154",
            "**** 합계 (VAT 포함) 179,480",
        )
        assertEquals(listOf("갓 튀김 어포", "미니페스츄리20CT"), r.products.map { it.name })
        assertEquals(listOf(1, 2), r.products.map { it.quantity })
        assertEquals(13_990, r.products[1].unitPrice)
        assertEquals(-2_800, r.items.single { it.discount }.amount)
        assertEquals(179_480, r.total)
    }

    @Test fun `취소 영수증의 합계 뒤 - 는 음수로 읽는다`() {
        assertEquals(-44_060, parse("***취소", "SOCKSTOP 양말7PR", "652158 1 10990 10,990-T", "합계 44,060-").total)
    }

    @Test fun `한 줄 품목도 읽는다`() {
        val r = parse("112233 무항생제 특란30구 1 9,490", "778899 우유 2.3L 2 7,980", "합계 17,470")
        assertEquals(listOf("무항생제 특란30구", "우유 2.3L"), r.products.map { it.name })
        assertEquals(listOf(1, 2), r.products.map { it.quantity })
        assertEquals(17_470, r.total)
    }

    @Test fun `OCR 이 개수를 놓친 숫자 줄도 단가와 금액이 같으면 1개로 읽는다`() {
        val n = ReceiptParser.parseNumberRow("608719 17290 17,290 T")!!
        assertEquals(1, n.quantity)
        assertEquals(17_290, n.amount)
    }

    @Test fun `숫자 줄이 아닌 것은 숫자 줄로 보지 않는다`() {
        assertNull(ReceiptParser.parseNumberRow("2024/03/24 12:58"))
        assertNull(ReceiptParser.parseNumberRow("Reg # 7 Trans # 117"))
        assertNull(ReceiptParser.parseNumberRow("1234 5678 9012"))
        assertNull(ReceiptParser.parseNumberRow("다목적테이블122"))
    }

    @Test fun `날짜 표기 여러 가지를 읽는다`() {
        assertEquals(LocalDate.of(2024, 3, 24) to LocalTime.of(12, 58), ReceiptParser.purchaseDateTime(listOf("거래일시 2024-03-24 12:58")))
        assertEquals(LocalDate.of(2023, 12, 28) to LocalTime.of(15, 43), ReceiptParser.purchaseDateTime(listOf("2023년 12월 28일", "15:43")))
        assertEquals(LocalDate.of(2024, 1, 5), ReceiptParser.purchaseDateTime(listOf("24/01/05 09:10")).first)
        assertEquals(null to null, ReceiptParser.purchaseDateTime(listOf("회원 만기일은 2021년11월30일입니다")))
    }
}
