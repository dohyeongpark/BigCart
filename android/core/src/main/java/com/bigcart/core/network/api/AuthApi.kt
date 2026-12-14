package com.bigcart.core.network.api

import com.bigcart.core.network.dto.EmailCheckResponse
import com.bigcart.core.network.dto.FindEmailRequest
import com.bigcart.core.network.dto.FindEmailResponse
import com.bigcart.core.network.dto.LoginRequest
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.PasswordResetCodeRequest
import com.bigcart.core.network.dto.PasswordResetCodeResponse
import com.bigcart.core.network.dto.PasswordResetRequest
import com.bigcart.core.network.dto.PasswordResetVerifyRequest
import com.bigcart.core.network.dto.PasswordResetVerifyResponse
import com.bigcart.core.network.dto.SignupRequest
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

    @POST("api/auth/login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    @POST("api/auth/logout")
    suspend fun logout()

    // ---- 아이디·비밀번호 찾기. TODO(B-서버): 서버 구현 필요. TODO(명세 9장): 경로·필드 추정. ----

    /** 이름 + 휴대폰 번호로 가입 이메일 찾기. 서버가 가린 이메일을 준다. 없으면 MEMBER_NOT_FOUND. */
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
