package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

// 필드명은 서버 auth 패키지의 dto(SignupRequestDto 등)와 대조했다(2026-12-14).

@Serializable
data class SignupRequest(
    val email: String,
    /** 8~64자. 서버 @Size 와 같은 규칙. */
    val password: String,
    val name: String,
    val phone: String,
    /** 생략(null)하면 서버가 CUSTOMER 로 가입시킨다. 쇼퍼 가입 화면이 생기면 SHOPPER 를 보낸다. */
    val role: Role? = null,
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

/** PUT /api/members/me/fcm-token. 서버 FcmTokenRequestDto 의 필드 이름이 token 이다. */
@Serializable
data class FcmTokenRequest(
    val token: String,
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
