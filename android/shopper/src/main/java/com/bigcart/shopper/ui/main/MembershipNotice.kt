package com.bigcart.shopper.ui.main

import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.network.dto.MembershipStatusDto
import java.time.LocalDate

/**
 * 마이 탭의 회원권 안내 한 장. 서버가 준 상태를 문구로만 바꾼다.
 * 만료가 가까운지, 지금 사진을 낼 수 있는지는 서버 값(canSubmit)을 그대로 따르고 앱이 날짜로 따지지 않는다.
 * [action] 이 있으면 그 이름의 버튼으로 회원권 촬영 화면에 간다.
 */
data class MembershipNotice(val title: String, val body: String, val tone: NoticeTone, val action: String? = null) {
    companion object {
        /** 승인이 유효한 쇼퍼에게만 안내가 있다. 승인이 아닌 쇼퍼는 인증 화면(ShopperPending)에서 안내한다. */
        fun from(dto: MembershipStatusDto?): MembershipNotice? {
            if (dto?.status != "APPROVED") return null
            val renewal = dto.renewal
            val until = dto.validUntil?.let { "${dottedDate(it)}까지" }
            val revocation = dto.revocation
            return when {
                revocation != null -> MembershipNotice(
                    "회원권 승인이 취소될 예정이에요",
                    listOfNotNull(
                        revocation.effectiveOn?.let { "${monthDay(it)}부터 새 주문을 받을 수 없어요. 맡은 주문은 끝까지 배달할 수 있어요." },
                        revocation.reason?.let { "사유: $it" },
                        when (renewal?.status) {
                            "PENDING" -> "다시 낸 사진을 관리자가 확인하고 있어요."
                            "REJECTED" -> "다시 낸 사진이 반려됐어요. 사유: ${renewal.rejectReason ?: "없음"}"
                            else -> "그 전에 카드 뒷면을 다시 찍어 올리면 관리자가 다시 확인해요.".takeIf { dto.canSubmit }
                        },
                    ).joinToString("\n"),
                    NoticeTone.Error,
                    action = "회원권 다시 인증하기".takeIf { dto.canSubmit },
                )
                renewal?.status == "PENDING" -> MembershipNotice(
                    "갱신 사진을 확인하고 있어요",
                    listOfNotNull("심사하는 동안에도", until, "지금처럼 주문을 받을 수 있어요.").joinToString(" "),
                    NoticeTone.Info,
                )
                renewal?.status == "REJECTED" -> MembershipNotice(
                    "회원권 갱신이 반려됐어요",
                    listOfNotNull(
                        "사유: ${renewal.rejectReason ?: "없음"}",
                        until?.let { "$it 지금 회원권으로 주문을 받을 수 있어요." },
                    ).joinToString("\n"),
                    NoticeTone.Error,
                    action = "회원권 다시 갱신하기".takeIf { dto.canSubmit },
                )
                dto.canSubmit -> MembershipNotice(
                    "회원권 만료가 가까워요",
                    listOfNotNull(until?.let { "$it 유효해요." }, "지금 갱신하면 남은 기간에 1년이 더해져요.").joinToString(" "),
                    NoticeTone.Info,
                    action = "회원권 갱신하기",
                )
                else -> null
            }
        }
    }
}

/** 서버 날짜(yyyy-MM-dd) → "2027.12.29". 형식이 다르면 원문 그대로. */
internal fun dottedDate(iso: String): String = iso.take(10).replace('-', '.')

/** 서버 날짜(yyyy-MM-dd) → "1월 6일". 형식이 다르면 원문 그대로. */
private fun monthDay(iso: String): String =
    runCatching { LocalDate.parse(iso.take(10)).let { "${it.monthValue}월 ${it.dayOfMonth}일" } }.getOrDefault(iso)
