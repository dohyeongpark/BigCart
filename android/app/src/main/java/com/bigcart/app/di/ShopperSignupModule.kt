package com.bigcart.app.di

import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.shopper.data.repository.ShopperSignupRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/**
 * 쇼퍼 가입 화면(shopper 모듈)이 customer 모듈의 인증 저장소를 쓰게 잇는다. shopper 는 customer 에 의존하지 않아서 app 에 둔다.
 * 로그인은 쇼퍼 역할만 받고 자동 로그인은 켜지 않는다(가입 중 사진 업로드에만 쓰는 세션).
 */
class AuthBackedShopperSignupRepository @Inject constructor(private val auth: AuthRepository) : ShopperSignupRepository {
    override suspend fun isEmailAvailable(email: String): Result<Boolean> = auth.isEmailAvailable(email)
    override suspend fun isNicknameAvailable(nickname: String): Result<Boolean> = auth.isNicknameAvailable(nickname)
    override suspend fun signup(request: SignupRequest): Result<Unit> = auth.signup(request)
    override suspend fun login(email: String, password: String): Result<LoginResponse> =
        auth.login(email, password, autoLogin = false, expectedRole = Role.SHOPPER)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ShopperSignupModule {
    @Binds abstract fun bind(impl: AuthBackedShopperSignupRepository): ShopperSignupRepository
}
