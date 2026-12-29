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
    /**
     * 선택. 생략(null)하면 닉네임 없이 가입한다. 앞뒤 공백을 뺀 2~20자, 비속어 없음, 다른 회원과 겹치면 안 된다.
     * 겹치면 409 NICKNAME_DUPLICATED, 비속어면 400 NICKNAME_NOT_ALLOWED.
     */
    val nickname: String? = null,
)

/** GET /api/auth/email-check, GET /api/auth/nickname-check 응답(서버 DuplicateCheckResponseDto). */
@Serializable
data class EmailCheckResponse(
    val available: Boolean,
)

/**
 * 닉네임 규칙 가운데 앱이 보내기 전에 먼저 보는 것. 서버 member.domain.Nickname 이 기준이다.
 * 글자 수는 서버와 같고(앞뒤 공백을 뺀 2~20자), 쓸 수 없는 글자는 서버 규칙의 일부만 본다.
 * 비속어·중복과 나머지 글자 규칙(이모지를 꾸미는 글자, 겹쳐 쌓은 결합 문자)은 서버가 판단한다.
 */
object NicknameRule {
    const val MIN_LENGTH = 2
    const val MAX_LENGTH = 20
    /** 쓸 수 없는 글자가 있을 때의 안내. 서버가 거절할 때의 문구와 같다. */
    const val CHARACTER_MESSAGE = "닉네임에 쓸 수 없는 글자가 있어요. 보이지 않는 글자나 줄바꿈은 빼 주세요."

    private const val SPACE = 0x20
    /** 이모지를 잇는 글자. 가족 이모지처럼 이모지 안에서는 쓸 수 있어 서버에 맡긴다. */
    private const val ZERO_WIDTH_JOINER = 0x200D
    /** 글자 종류로는 보이는 글자지만 화면에는 빈칸으로 나오는 글자(한글 채움 문자, 점자 빈칸). */
    private val BLANK_LOOKING = setOf(0x115F, 0x1160, 0x2800, 0x3164, 0xFFA0)

    fun isValidLength(nickname: String): Boolean = nickname.trim().length in MIN_LENGTH..MAX_LENGTH

    /**
     * 화면을 깨뜨리는 글자가 들어 있는지: 제어 문자·줄바꿈, 보이지 않는 글자, 글자 방향을 바꾸는 문자, 보통 빈칸이 아닌 빈칸.
     * 여기서 걸리는 글자는 서버도 모두 거절한다. 걸리지 않아도 서버가 거절할 수 있다.
     */
    fun hasBlockedCharacter(nickname: String): Boolean {
        val text = nickname.trim()
        var i = 0
        while (i < text.length) {
            val codePoint = text.codePointAt(i)
            i += Character.charCount(codePoint)
            if (isBlocked(codePoint)) return true
        }
        return false
    }

    private fun isBlocked(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
        Character.CONTROL, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> true
        Character.FORMAT -> codePoint != ZERO_WIDTH_JOINER
        Character.SPACE_SEPARATOR -> codePoint != SPACE
        else -> codePoint in BLANK_LOOKING
    }

    /**
     * 서버가 닉네임을 INVALID_INPUT 으로 거절했을 때 보여 줄 문구.
     * 글자 수가 맞는데 거절됐으면 글자 때문이고, 아니면 화면이 쓰는 글자 수 안내([lengthMessage])다.
     */
    fun invalidMessage(nickname: String, lengthMessage: String): String =
        if (isValidLength(nickname)) CHARACTER_MESSAGE else lengthMessage
}

/**
 * 가입할 때의 휴대폰 번호 형식. 서버 SignupRequestDto 의 phone 규칙과 같다:
 * 01 로 시작하는 숫자 10~11자리이고, 010-1234-5678 처럼 하이픈이나 빈칸으로 끊어 써도 된다.
 * 어기면 서버가 400 INVALID_INPUT 으로 거절하므로 가입 화면이 보내기 전에 먼저 본다.
 */
object PhoneRule {
    private val PATTERN = Regex("^01[0-9][- ]?[0-9]{3,4}[- ]?[0-9]{4}$")
    const val MESSAGE = "휴대폰 번호를 숫자 10~11자리로 입력해 주세요."

    /** 앞뒤 공백은 보내기 전에 빼므로 빼고 본다. */
    fun isValid(phone: String): Boolean = PATTERN.matches(phone.trim())
}

/** PUT /api/members/me/nickname 요청(서버 NicknameRequestDto). */
@Serializable
data class NicknameRequest(
    val nickname: String,
)

/**
 * POST /api/auth/withdraw 요청(서버 WithdrawRequestDto). 본인 확인용으로 지금 비밀번호를 다시 보낸다.
 * 틀리면 400 INVALID_PASSWORD, 같은 접속 주소에서 10분에 5번 넘게 틀리면 429 TOO_MANY_REQUESTS.
 */
@Serializable
data class WithdrawRequest(
    val password: String,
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

/**
 * POST /api/auth/logout 요청(서버 LogoutRequestDto). 이 기기의 FCM 토큰을 보내면 서버는 저장된 토큰이 이것과 같을 때만 지운다.
 * 같은 계정으로 나중에 로그인한 다른 기기의 푸시를 끊지 않기 위해서다.
 * 이 기기가 토큰을 받은 적이 없으면 null(본문은 빈 객체)이고, 서버는 아무 토큰도 지우지 않는다.
 */
@Serializable
data class LogoutRequest(
    val fcmToken: String? = null,
)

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
