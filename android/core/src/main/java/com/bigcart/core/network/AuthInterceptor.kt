package com.bigcart.core.network

import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.util.memberIdOf
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject

/**
 * 이 회원의 토큰으로만 보내야 하는 요청이라는 표시(Retrofit `@Tag`).
 * 화면과 상관없이 뒤에서 보내는 요청은 그사이 다른 회원이 로그인했을 수 있어서, 토큰을 붙이는 순간에 확인한다.
 * 다른 회원의 토큰이면 보내지 않고, 부른 쪽에는 네트워크 오류로 보인다.
 */
data class TokenOwner(val memberId: Long)

/**
 * 모든 요청에 Authorization: Bearer {JWT} 를 붙인다.
 * 토큰을 붙인 요청이 401 이면 토큰이 만료·무효인 것이라 세션을 지우고 [TokenStore.sessionExpired] 를 알린다.
 * (로그인 실패 INVALID_CREDENTIALS 도 401 이지만 그때는 붙인 토큰이 없어서 해당하지 않는다.)
 */
class AuthInterceptor internal constructor(
    private val accessToken: () -> String?,
    private val expireSession: (token: String) -> Unit,
) : Interceptor {
    @Inject constructor(tokenStore: TokenStore) : this(tokenStore::cachedAccessToken, tokenStore::expireSession)

    override fun intercept(chain: Interceptor.Chain): Response {
        val token = accessToken()
        val original = chain.request()
        val owner = original.tag(TokenOwner::class.java)
        if (owner != null && token?.let(::memberIdOf) != owner.memberId) throw IOException("다른 회원으로 바뀌어 보내지 않은 요청")
        if (token.isNullOrBlank() || isAuthEndpoint(original.url.encodedPath)) {
            return chain.proceed(original)
        }
        val response = chain.proceed(original.newBuilder().header("Authorization", "Bearer $token").build())
        if (response.code == 401) expireSession(token)
        return response
    }

    companion object {
        /**
         * 로그인·가입·계정 찾기는 토큰 없이 부른다. 남은 토큰 때문에 401 이 세션 만료로 오해되지 않게 한다.
         * 로그아웃과 회원 탈퇴는 로그인한 회원의 요청이라 토큰을 붙인다.
         */
        internal fun isAuthEndpoint(path: String): Boolean =
            path.startsWith("/api/auth/") && TOKEN_AUTH_PATHS.none { path.startsWith(it) }

        private val TOKEN_AUTH_PATHS = listOf("/api/auth/logout", "/api/auth/withdraw")
    }
}
