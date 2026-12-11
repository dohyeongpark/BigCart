package com.bigcart.core.network

import com.bigcart.core.datastore.TokenStore
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/** 모든 요청에 Authorization: Bearer {JWT} 를 붙인다. */
class AuthInterceptor @Inject constructor(
    private val tokenStore: TokenStore,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = tokenStore.cachedAccessToken()
        val request = if (token.isNullOrBlank()) {
            chain.request()
        } else {
            chain.request().newBuilder().header("Authorization", "Bearer $token").build()
        }
        return chain.proceed(request)
    }
}
