package com.bigcart.shopper.data.repository

import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.SignupRequest

/**
 * 쇼퍼 가입에 필요한 인증 API(GET /api/auth/email-check, GET /api/auth/nickname-check, POST /api/auth/signup, POST /api/auth/login).
 * 인증 저장소(AuthRepository)는 customer 모듈에 있어서 구현은 app 모듈의 어댑터가 맡는다.
 */
interface ShopperSignupRepository {
    suspend fun isEmailAvailable(email: String): Result<Boolean>
    suspend fun isNicknameAvailable(nickname: String): Result<Boolean>
    suspend fun signup(request: SignupRequest): Result<Unit>

    /** 쇼퍼 세션으로 로그인한다(자동 로그인 없음). 이후 사진 업로드가 이 토큰을 쓴다. */
    suspend fun login(email: String, password: String): Result<LoginResponse>
}
