package com.bigcart.core.network.api

import com.bigcart.core.network.dto.EmailCheckResponse
import com.bigcart.core.network.dto.LoginRequest
import com.bigcart.core.network.dto.LoginResponse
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
}
