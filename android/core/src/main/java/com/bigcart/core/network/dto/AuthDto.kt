package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

// TODO(명세 9장): 필드명·필수 여부를 명세서 9장 API 표와 맞춰 확인한다.

@Serializable
data class SignupRequest(
    val email: String,
    val password: String,
    val name: String,
    val phone: String,
)

@Serializable
data class EmailCheckResponse(
    val available: Boolean,
)

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
)

@Serializable
data class LoginResponse(
    val accessToken: String,
    /** CUSTOMER / SHOPPER. 홈 화면 분기에 그대로 쓴다. */
    val role: Role,
    /** 쇼퍼만 의미 있음. false 면 "인증 대기 중" 화면. */
    val approved: Boolean = true,
)

@Serializable
enum class Role { CUSTOMER, SHOPPER }

@Serializable
data class FcmTokenRequest(
    val fcmToken: String,
)
