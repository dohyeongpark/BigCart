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
)

/** 서버 오류 응답 본문. 서버 ErrorResponseDto(code, message) 와 같은 모양이다. */
@Serializable
data class ErrorResponse(
    val code: String,
    val message: String? = null,
)
