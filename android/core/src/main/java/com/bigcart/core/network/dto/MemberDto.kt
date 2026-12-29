package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class MemberDto(
    val id: Long,
    val email: String,
    val name: String,
    val phone: String,
    val role: Role,
    /** 명세 F14 Stamp 수(서버 MeResponseDto.stampCount). */
    val stampCount: Int = 0,
    /** 닉네임. 정하지 않았으면 null(서버 MeResponseDto.nickname). */
    val nickname: String? = null,
    /** Stamp 등급(서버 MeResponseDto.grade: WELCOME·SILVER·GOLD·VIP). 화면 이름은 [gradeLabel]. */
    val grade: String? = null,
    /** 프로필 사진 경로(/uploads/profile/파일명). 없으면 null. 화면에서는 ProfileAvatar 가 서버 주소를 붙인다. */
    val profileImageUrl: String? = null,
) {
    /** 화면에 쓰는 등급 이름. 앱이 모르는 등급이면 null. */
    val gradeLabel: String?
        get() = when (grade) {
            "WELCOME" -> "웰컴"
            "SILVER" -> "실버"
            "GOLD" -> "골드"
            "VIP" -> "VIP"
            else -> null
        }
}

/**
 * PUT /api/members/me 요청(서버 MemberUpdateRequestDto). 이름과 휴대폰 번호만 고친다(이메일은 고치지 않는다).
 * 이름은 50자까지, 휴대폰 번호는 가입할 때와 같은 형식([PhoneRule])이다. 어기면 400 INVALID_INPUT.
 */
@Serializable
data class MemberUpdateRequest(
    val name: String,
    val phone: String,
)

/** GET /api/notifications 한 줄. type 은 서버 notification.type(STATUS_CHANGED, ITEM_SOLD_OUT 등). */
@Serializable
data class NotificationDto(
    val id: Long,
    val type: String,
    val title: String,
    val body: String,
    val orderId: Long? = null,
    val read: Boolean,
    val createdAt: String,
    /** 소분 구매 알림이면 방 번호. TODO(B-서버): notification 에 room_id 추가. */
    val roomId: Long? = null,
)

/** 서버 오류 응답 본문. 서버 ErrorResponseDto(code, message) 와 같은 모양이다. */
@Serializable
data class ErrorResponse(
    val code: String,
    val message: String? = null,
)
