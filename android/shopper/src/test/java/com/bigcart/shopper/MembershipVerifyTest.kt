package com.bigcart.shopper

import com.bigcart.shopper.membership.BackCheck
import com.bigcart.shopper.membership.FrontCheck
import com.bigcart.shopper.membership.MembershipCardType
import com.bigcart.shopper.membership.MembershipCardVerifier
import com.bigcart.shopper.receipt.OcrFragment
import com.bigcart.shopper.receipt.OcrPrivacy
import com.bigcart.shopper.receipt.OcrRow
import com.bigcart.shopper.receipt.PhotoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 회원권 인증·개인정보 제거·사진 품질 규칙. 카드 글자 배치는 docs/ocr_test/membership_card 사진을 본떴고,
 * 회원번호·이름은 가상 값이다(원본 사진은 개인정보라 저장소에 없다).
 */
class MembershipVerifyTest {
    private fun rows(vararg lines: String) = lines.mapIndexed { i, t -> OcrRow(t, i * 40, i * 40 + 30) }

    // 카드뒷면test1·2 배치
    private val back = rows(
        "본 카드는 대여가 되지 않습니다",
        "912345678900 G 1",
        "김쇼퍼",
        "56",
        "KOREA MEMBER",
        "SINCE 2017/12",
    )

    // ---------------- 뒷면 ----------------

    @Test fun `뒷면에서 회원번호와 이름을 뽑고 회원 이름과 같으면 통과한다`() {
        val r = MembershipCardVerifier.checkBack(back, "김쇼퍼", null) as BackCheck.Ok
        assertEquals("김쇼퍼", r.name)
        assertEquals(12, r.memberNumber.length)
        assertEquals(MembershipCardType.GOLD_STAR, r.type)
    }

    @Test fun `회원번호는 확인 화면용 전체 값과 끝 2자리만 남긴 값이 있고 로그에는 가려진다`() {
        val r = MembershipCardVerifier.checkBack(back, "김쇼퍼", null) as BackCheck.Ok
        assertEquals("●●●● ●●●● ●●00", r.memberNumber.masked)
        assertEquals("확인 화면용 전체 번호", "9123 4567 8900", r.memberNumber.full)
        assertFalse("로그 문자열은 계속 가린다", "9123" in r.toString())
        assertFalse("912345678900" in r.toString())
    }

    @Test fun `이름이 다르면 거절한다`() {
        assertEquals(
            BackCheck.Rejected(MembershipCardVerifier.REASON_NAME_MISMATCH),
            MembershipCardVerifier.checkBack(back, "박도형", null),
        )
    }

    @Test fun `이름 비교는 띄어쓰기와 영문 대소문자를 무시한다`() {
        assertTrue(MembershipCardVerifier.checkBack(back, "김 쇼퍼", null) is BackCheck.Ok)
        val eng = rows("본 카드는 대여가 되지 않습니다", "9123 4567 8900 B 1", "HONG GILDONG", "KOREA MEMBER SINCE 2020/01")
        val r = MembershipCardVerifier.checkBack(eng, "Hong Gildong", null) as BackCheck.Ok
        assertEquals(MembershipCardType.BUSINESS, r.type)
    }

    @Test fun `회원번호 자리 수가 모자라면 거절한다`() {
        val bad = rows("본 카드는 대여가 되지 않습니다", "91234567 G 1", "김쇼퍼", "KOREA MEMBER")
        assertEquals(BackCheck.Rejected(MembershipCardVerifier.REASON_NO_NUMBER), MembershipCardVerifier.checkBack(bad, "김쇼퍼", null))
    }

    @Test fun `11자리 회원번호 카드도 통과하고 종류 글자를 읽는다`() {
        // 실물 카드(2026-12-21 확인) 줄 순서: 11자리 번호·종류·가족 번호 → 한글 이름 → 영문 이름 → 바코드 숫자 → KOREA MEMBER SINCE
        val card = rows("91234567801 G 2", "김쇼퍼", "KIM SHOPPER", "851", "KOREA MEMBER", "SINCE 2018/04")
        val r = MembershipCardVerifier.checkBack(card, "김쇼퍼", null)
        assertTrue(r.toString(), r is BackCheck.Ok)
        val ok = r as BackCheck.Ok
        assertEquals("●●●● ●●●● ●01", ok.memberNumber.masked)
        assertEquals("9123 4567 801", ok.memberNumber.full)
        assertEquals(MembershipCardType.GOLD_STAR, ok.type)
    }

    @Test fun `뒷면이 아니면 거절한다`() {
        val front = rows("COSTCO", "WHOLESALE", "GOLD STAR MEMBER", "WWW.COSTCO.COM")
        assertEquals(BackCheck.Rejected(MembershipCardVerifier.REASON_NOT_BACK), MembershipCardVerifier.checkBack(front, "김쇼퍼", null))
    }

    @Test fun `이름 줄을 못 읽으면 거절한다`() {
        val noName = rows("본 카드는 대여가 되지 않습니다", "912345678900 G 1", "56", "KOREA MEMBER SINCE 2017/12")
        assertEquals(BackCheck.Rejected(MembershipCardVerifier.REASON_NO_NAME), MembershipCardVerifier.checkBack(noName, "김쇼퍼", null))
    }

    @Test fun `앞면 종류와 뒷면 종류 글자가 다르면 거절한다`() {
        assertEquals(
            BackCheck.Rejected(MembershipCardVerifier.REASON_TYPE_MISMATCH),
            MembershipCardVerifier.checkBack(back, "김쇼퍼", MembershipCardType.BUSINESS),
        )
        assertTrue(MembershipCardVerifier.checkBack(back, "김쇼퍼", MembershipCardType.EXECUTIVE) is BackCheck.Ok)
    }

    @Test fun `이름 후보는 고정 문구와 숫자 줄을 빼고 고른다`() {
        assertNull(MembershipCardVerifier.nameCandidate("KOREA MEMBER"))
        assertNull(MembershipCardVerifier.nameCandidate("본 카드는 대여가 되지 않습니다"))
        assertNull(MembershipCardVerifier.nameCandidate("912345678900 G 1"))
        assertEquals("홍길동", MembershipCardVerifier.nameCandidate("홍 길동"))
    }

    // ---------------- 앞면(지금은 흐름에서 뺌, 규칙은 유지) ----------------

    @Test fun `지금은 앞면 확인을 빼고 뒷면부터 시작한다`() {
        assertFalse(MembershipCardVerifier.CHECK_FRONT)
    }

    @Test fun `앞면은 로고와 카드 종류 한 가지가 보여야 한다`() {
        assertEquals(FrontCheck.Ok(MembershipCardType.EXECUTIVE), MembershipCardVerifier.checkFront(rows("COSTCO", "WHOLESALE", "EXECUTIVE MEMBER", "COSTCO.COM NON-TRANSFERABLE")))
        assertEquals(FrontCheck.Ok(MembershipCardType.GOLD_STAR), MembershipCardVerifier.checkFront(rows("C0STCO WHOLESALE", "GOLD STAR MEMBER")))
        assertEquals(FrontCheck.Ok(MembershipCardType.BUSINESS), MembershipCardVerifier.checkFront(rows("COSTCO", "BUSINESS MEMBER")))
    }

    @Test fun `앞면이 아니거나 카드가 여러 장이거나 뒷면이면 거절한다`() {
        assertEquals(FrontCheck.Rejected(MembershipCardVerifier.REASON_NOT_FRONT), MembershipCardVerifier.checkFront(rows("이마트 회원카드")))
        assertEquals(
            FrontCheck.Rejected(MembershipCardVerifier.REASON_MANY_CARDS),
            MembershipCardVerifier.checkFront(rows("COSTCO WHOLESALE", "EXECUTIVE MEMBER", "GOLD STAR MEMBER")),
        )
        assertEquals(FrontCheck.Rejected(MembershipCardVerifier.REASON_BACK_SHOWN), MembershipCardVerifier.checkFront(back))
    }

    // ---------------- 개인정보 제거 ----------------

    @Test fun `회원번호 카드번호 라벨 줄은 빼고 긴 숫자는 가린다`() {
        val out = OcrPrivacy.scrub(
            rows("회원번호: 097200000002", "현대카드 5432-12**-****-3456", "174953 1 44490 44,490 T", "T)1899-9900", "MEMBER NO 1234"),
        ).map { it.text }
        assertEquals(listOf("현대카드 ###", "174953 1 44490 44,490 T", "T)1899-9900"), out)
    }

    @Test fun `띄어 쓴 12자리 회원번호도 찾는다`() {
        assertEquals(12, OcrPrivacy.findMemberNumber("9123 4567 8900 G 1")!!.length)
        assertNull(OcrPrivacy.findMemberNumber("174953 1 44490 44,490"))
    }

    // ---------------- 사진 품질 ----------------

    private fun frag(h: Int, conf: Float? = null) = OcrFragment("글자", 0, 0, 100, h, conf)

    @Test fun `글자가 없거나 너무 작거나 흐리면 다시 찍으라고 알린다`() {
        assertEquals(PhotoQuality.Issue.NO_TEXT, PhotoQuality.check(emptyList()))
        assertEquals(PhotoQuality.Issue.TOO_SMALL, PhotoQuality.check(List(5) { frag(8) }))
        assertEquals(PhotoQuality.Issue.TOO_SMALL, PhotoQuality.check(List(5) { frag(13) }, longSide = 4000))
        assertEquals(PhotoQuality.Issue.BLURRY, PhotoQuality.check(List(5) { frag(30, 0.3f) }, longSide = 1600))
        assertNull(PhotoQuality.check(List(5) { frag(30, 0.9f) }, longSide = 1600))
    }
}
