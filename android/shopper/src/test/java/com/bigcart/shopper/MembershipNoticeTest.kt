package com.bigcart.shopper

import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.network.dto.MembershipRenewalDto
import com.bigcart.core.network.dto.MembershipRevocationDto
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.shopper.ui.main.MembershipNotice
import com.bigcart.shopper.ui.pending.ShopperApproval
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 만료 전 갱신과 승인 취소 예정 안내(마이 탭), 승인 취소 뒤의 인증 화면. */
class MembershipNoticeTest {

    private val approved = MembershipStatusDto("APPROVED", validUntil = "2027-01-20", renewableFrom = "2026-12-21")

    @Test fun `승인이 아니거나 만료가 멀면 안내가 없다`() {
        assertNull(MembershipNotice.from(null))
        assertNull(MembershipNotice.from(MembershipStatusDto()))
        assertNull(MembershipNotice.from(MembershipStatusDto("PENDING")))
        assertNull(MembershipNotice.from(MembershipStatusDto("EXPIRED", validUntil = "2026-12-01", canSubmit = true)))
        assertNull(MembershipNotice.from(approved))
    }

    @Test fun `서버가 낼 수 있다고 하면 만료일과 갱신 버튼을 보여 준다`() {
        val notice = MembershipNotice.from(approved.copy(canSubmit = true))!!

        assertEquals("회원권 만료가 가까워요", notice.title)
        assertEquals("2027.01.20까지 유효해요. 지금 갱신하면 남은 기간에 1년이 더해져요.", notice.body)
        assertEquals("회원권 갱신하기", notice.action)
        assertEquals(NoticeTone.Info, notice.tone)
    }

    @Test fun `앱은 날짜로 갱신 가능 여부를 따지지 않는다`() {
        // 갱신 가능일이 지난 것처럼 보여도 서버가 canSubmit 을 주지 않으면 버튼이 없다.
        assertNull(MembershipNotice.from(approved.copy(renewableFrom = "2000-01-01", validUntil = "2000-01-31")))
    }

    @Test fun `갱신 심사 중이면 버튼 없이 그동안 주문을 받을 수 있다고 알린다`() {
        val notice = MembershipNotice.from(approved.copy(renewal = MembershipRenewalDto("PENDING")))!!

        assertEquals("갱신 사진을 확인하고 있어요", notice.title)
        assertEquals("심사하는 동안에도 2027.01.20까지 지금처럼 주문을 받을 수 있어요.", notice.body)
        assertNull(notice.action)
    }

    @Test fun `갱신이 반려되면 사유와 기존 만료일을 보여 주고 다시 낼 수 있다`() {
        val notice = MembershipNotice.from(approved.copy(canSubmit = true, renewal = MembershipRenewalDto("REJECTED", "글자가 안 보여요")))!!

        assertEquals("회원권 갱신이 반려됐어요", notice.title)
        assertEquals("사유: 글자가 안 보여요\n2027.01.20까지 지금 회원권으로 주문을 받을 수 있어요.", notice.body)
        assertEquals("회원권 다시 갱신하기", notice.action)
        assertEquals(NoticeTone.Error, notice.tone)
    }

    @Test fun `승인 취소 예정이면 효력일과 사유를 보여 주고 다시 인증할 수 있다`() {
        val revoked = approved.copy(canSubmit = true, revocation = MembershipRevocationDto("다른 사람 카드로 확인됐어요", "2027-01-06"))

        val notice = MembershipNotice.from(revoked)!!

        assertEquals("회원권 승인이 취소될 예정이에요", notice.title)
        assertEquals(
            "1월 6일부터 새 주문을 받을 수 없어요. 맡은 주문은 끝까지 배달할 수 있어요.\n사유: 다른 사람 카드로 확인됐어요\n그 전에 카드 뒷면을 다시 찍어 올리면 관리자가 다시 확인해요.",
            notice.body,
        )
        assertEquals("회원권 다시 인증하기", notice.action)
        assertEquals(NoticeTone.Error, notice.tone)
    }

    @Test fun `취소 예정에 다시 낸 사진이 심사 중이면 버튼이 없고 반려되면 다시 낼 수 있다`() {
        val revocation = MembershipRevocationDto("확인이 필요해요", "2027-01-06")

        val pending = MembershipNotice.from(approved.copy(revocation = revocation, renewal = MembershipRenewalDto("PENDING")))!!
        val rejected = MembershipNotice.from(approved.copy(canSubmit = true, revocation = revocation, renewal = MembershipRenewalDto("REJECTED", "같은 사진이에요")))!!

        assertTrue(pending.body.endsWith("다시 낸 사진을 관리자가 확인하고 있어요."))
        assertNull(pending.action)
        assertTrue(rejected.body.endsWith("다시 낸 사진이 반려됐어요. 사유: 같은 사진이에요"))
        assertEquals("회원권 다시 인증하기", rejected.action)
    }

    @Test fun `승인 취소의 효력이 생기면 인증 화면이 사유를 보여 준다`() {
        val dto = MembershipStatusDto("REVOKED", canSubmit = true, revocation = MembershipRevocationDto("다른 사람 카드예요", "2026-12-29"))

        assertEquals(ShopperApproval.Revoked("다른 사람 카드예요"), ShopperApproval.from(dto))
        assertEquals(ShopperApproval.Revoked(null), ShopperApproval.from(MembershipStatusDto("REVOKED")))
    }

    @Test fun `서버 응답의 갱신과 승인 취소 값을 읽고 옛 응답도 그대로 읽는다`() {
        val json = Json { ignoreUnknownKeys = true }
        val now = json.decodeFromString<MembershipStatusDto>(
            """{"status":"APPROVED","rejectReason":null,"submittedAt":"2026-01-05T10:00:00","reviewedAt":"2026-01-05T11:00:00",
               "validUntil":"2027-01-05","canSubmit":true,"renewableFrom":"2026-12-06",
               "renewal":{"status":"REJECTED","rejectReason":"흐려요","submittedAt":"2026-12-20T09:00:00","reviewedAt":"2026-12-21T09:00:00"},
               "revocation":{"reason":"확인 필요","effectiveOn":"2027-01-06","revokedAt":"2026-12-29T15:00:00"}}""",
        )
        val old = json.decodeFromString<MembershipStatusDto>(
            """{"status":"APPROVED","rejectReason":null,"submittedAt":null,"reviewedAt":null,"validUntil":"2027-01-05"}""",
        )

        assertTrue(now.canSubmit)
        assertEquals("2026-12-06", now.renewableFrom)
        assertEquals(MembershipRenewalDto("REJECTED", "흐려요", "2026-12-20T09:00:00", "2026-12-21T09:00:00"), now.renewal)
        assertEquals(MembershipRevocationDto("확인 필요", "2027-01-06", "2026-12-29T15:00:00"), now.revocation)
        assertFalse(old.canSubmit)
        assertNull(old.renewal)
        assertNull(old.revocation)
    }
}
