package com.bigcart.app

import com.bigcart.app.di.AuthBackedShopperSignupRepository
import com.bigcart.core.network.dto.FindEmailResponse
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.customer.data.repository.AuthRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** 쇼퍼 가입 어댑터: 가입 중 로그인은 쇼퍼 역할만, 자동 로그인 없이. 나머지는 그대로 넘긴다. */
class AuthBackedShopperSignupRepositoryTest {
    private val auth = RecordingAuth()
    private val repo = AuthBackedShopperSignupRepository(auth)

    @Test fun `가입 중 로그인은 쇼퍼 역할로만 하고 자동 로그인을 켜지 않는다`() = runBlocking {
        repo.login("shopper@example.com", "password-1201")

        assertEquals(Login("shopper@example.com", "password-1201", autoLogin = false, expectedRole = Role.SHOPPER), auth.logins.single())
    }

    @Test fun `가입 요청과 중복 확인은 그대로 넘긴다`() = runBlocking {
        val request = SignupRequest("shopper@example.com", "password-1201", "이서진", "010-0000-1201", role = Role.SHOPPER, nickname = "서진쇼퍼")
        repo.signup(request)
        repo.isEmailAvailable("shopper@example.com")
        repo.isNicknameAvailable("서진쇼퍼")

        assertSame(request, auth.signups.single())
        assertEquals(listOf("email:shopper@example.com", "nickname:서진쇼퍼"), auth.checks)
    }

    private data class Login(val email: String, val password: String, val autoLogin: Boolean, val expectedRole: Role?)

    /** 부른 값만 기록하는 손으로 쓴 대역. 이 어댑터가 쓰지 않는 기능은 비워 둔다. */
    private class RecordingAuth : AuthRepository {
        val logins = mutableListOf<Login>()
        val signups = mutableListOf<SignupRequest>()
        val checks = mutableListOf<String>()

        override suspend fun signup(request: SignupRequest): Result<Unit> { signups += request; return Result.success(Unit) }
        override suspend fun isEmailAvailable(email: String): Result<Boolean> { checks += "email:$email"; return Result.success(true) }
        override suspend fun isNicknameAvailable(nickname: String): Result<Boolean> { checks += "nickname:$nickname"; return Result.success(true) }
        override suspend fun login(email: String, password: String, autoLogin: Boolean, expectedRole: Role?): Result<LoginResponse> {
            logins += Login(email, password, autoLogin, expectedRole)
            return Result.success(LoginResponse("token", Role.SHOPPER, approved = false))
        }
        override suspend fun logout(): Result<Unit> = TODO()
        override suspend fun findEmail(name: String, phone: String): Result<FindEmailResponse> = TODO()
        override suspend fun requestPasswordResetCode(email: String, name: String): Result<Int> = TODO()
        override suspend fun verifyPasswordResetCode(email: String, code: String): Result<String> = TODO()
        override suspend fun resetPassword(resetToken: String, newPassword: String): Result<Unit> = TODO()
    }
}
