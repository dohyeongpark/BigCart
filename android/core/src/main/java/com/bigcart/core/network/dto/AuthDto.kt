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

// ---- 아이디·비밀번호 찾기 (TODO(명세 9장): 필드명 추정) ----

@Serializable
data class FindEmailRequest(val name: String, val phone: String)

@Serializable
data class FindEmailResponse(
    /** 서버가 가린 이메일(예: bi***@gmail.com). 앱은 그대로 표시한다. */
    val maskedEmail: String,
    /** 가입일(yyyy-MM-dd). */
    val joinedAt: String,
)

@Serializable
data class PasswordResetCodeRequest(val email: String, val name: String)

@Serializable
data class PasswordResetCodeResponse(
    /** 인증번호 유효 시간(초). 화면의 남은 시간 표시에 쓴다. */
    val expiresInSeconds: Int = 180,
)

@Serializable
data class PasswordResetVerifyRequest(val email: String, val code: String)

@Serializable
data class PasswordResetVerifyResponse(
    /** 새 비밀번호 변경에만 쓰는 일회용 토큰. */
    val resetToken: String,
)

@Serializable
data class PasswordResetRequest(val resetToken: String, val newPassword: String)
