package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class MemberDto(
    val id: Long,
    val email: String,
    val name: String,
    val phone: String,
    val role: Role,
)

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

/** 서버 오류 응답 본문. TODO(명세 9장): 실제 오류 응답 형식과 맞추기. */
@Serializable
data class ErrorResponse(
    val code: String,
    val message: String? = null,
)
