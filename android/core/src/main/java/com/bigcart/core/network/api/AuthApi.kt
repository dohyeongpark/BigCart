package com.bigcart.core.network.api

import com.bigcart.core.network.dto.EmailCheckResponse
import com.bigcart.core.network.dto.FindEmailRequest
import com.bigcart.core.network.dto.FindEmailResponse
import com.bigcart.core.network.dto.LoginRequest
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.LogoutRequest
import com.bigcart.core.network.dto.PasswordResetCodeRequest
import com.bigcart.core.network.dto.PasswordResetCodeResponse
import com.bigcart.core.network.dto.PasswordResetRequest
import com.bigcart.core.network.dto.PasswordResetVerifyRequest
import com.bigcart.core.network.dto.PasswordResetVerifyResponse
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.core.network.dto.WithdrawRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

// TODO(명세 9장): 경로를 명세서 API 표와 대조. 서버(B)와 다르면 이 파일만 고친다.
interface AuthApi {
    @POST("api/auth/signup")
    suspend fun signup(@Body body: SignupRequest)

    @GET("api/auth/email-check")
    suspend fun checkEmail(@Query("email") email: String): EmailCheckResponse

    /**
     * 닉네임 확인(글자 수·비속어·중복). 이미 쓰는 닉네임이면 available=false.
     * 2~20자가 아니면 400 INVALID_INPUT, 비속어가 있으면 400 NICKNAME_NOT_ALLOWED.
     */
    @GET("api/auth/nickname-check")
    suspend fun checkNickname(@Query("nickname") nickname: String): EmailCheckResponse

    /** 같은 계정에 같은 접속 주소에서 10분에 5번 넘게 시도하면 429 TOO_MANY_REQUESTS. */
    @POST("api/auth/login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    /** 본문을 항상 보낸다. 본문 없이 부르면 서버는 옛 앱으로 보고 저장된 FCM 토큰을 어느 기기 것이든 지운다. */
    @POST("api/auth/logout")
    suspend fun logout(@Body body: LogoutRequest)

    /**
     * 회원 탈퇴(204). 로그인한 회원의 요청이라 토큰을 붙여 보낸다(AuthInterceptor).
     * 비밀번호가 틀리면 400 INVALID_PASSWORD, 여러 번 틀리면 429 TOO_MANY_REQUESTS,
     * 끝나지 않은 주문이나 모집 중인 소분 방이 있으면 409 WITHDRAWAL_BLOCKED.
     */
    @POST("api/auth/withdraw")
    suspend fun withdraw(@Body body: WithdrawRequest)

    // ---- 아이디·비밀번호 찾기. 서버 Swagger 와 경로·필드 같음(2026-12-17). ----

    /** 이름 + 휴대폰 번호로 가입 이메일 찾기. 서버가 가린 이메일을 준다. 없으면 MEMBER_NOT_FOUND. 같은 접속 주소에서 10분에 5번 넘게 찾으면 429 TOO_MANY_REQUESTS. */
    @POST("api/auth/find-email")
    suspend fun findEmail(@Body body: FindEmailRequest): FindEmailResponse

    /** 비밀번호 재설정 인증번호 요청(이메일로 발송). 이메일·이름이 맞지 않으면 MEMBER_NOT_FOUND. */
    @POST("api/auth/password-reset/code")
    suspend fun requestPasswordResetCode(@Body body: PasswordResetCodeRequest): PasswordResetCodeResponse

    /** 인증번호 확인. 맞으면 재설정 토큰. 틀리면 INVALID_VERIFICATION_CODE, 시간 초과면 VERIFICATION_CODE_EXPIRED. */
    @POST("api/auth/password-reset/verify")
    suspend fun verifyPasswordResetCode(@Body body: PasswordResetVerifyRequest): PasswordResetVerifyResponse

    /** 새 비밀번호로 변경. */
    @POST("api/auth/password-reset")
    suspend fun resetPassword(@Body body: PasswordResetRequest)
}
