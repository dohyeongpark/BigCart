package com.bigcart.core.network

import com.bigcart.core.datastore.TokenStore
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * 모든 요청에 Authorization: Bearer {JWT} 를 붙인다.
 * 토큰을 붙인 요청이 401 이면 토큰이 만료·무효인 것이라 세션을 지우고 [TokenStore.sessionExpired] 를 알린다.
 * (로그인 실패 INVALID_CREDENTIALS 도 401 이지만 그때는 붙인 토큰이 없어서 해당하지 않는다.)
 */
class AuthInterceptor @Inject constructor(
    private val tokenStore: TokenStore,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = tokenStore.cachedAccessToken()
        val original = chain.request()
        if (token.isNullOrBlank() || isAuthEndpoint(original.url.encodedPath)) {
            return chain.proceed(original)
        }
        val response = chain.proceed(original.newBuilder().header("Authorization", "Bearer $token").build())
        if (response.code == 401) tokenStore.expireSession(token)
        return response
    }

    companion object {
        /** 로그인·가입·계정 찾기는 토큰 없이 부른다. 남은 토큰 때문에 401 이 세션 만료로 오해되지 않게 한다. */
        internal fun isAuthEndpoint(path: String): Boolean =
            path.startsWith("/api/auth/") && !path.startsWith("/api/auth/logout")
    }
}
