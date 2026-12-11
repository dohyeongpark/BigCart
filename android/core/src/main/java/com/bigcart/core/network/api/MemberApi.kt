package com.bigcart.core.network.api

import com.bigcart.core.network.dto.FcmTokenRequest
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NotificationDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PUT

interface MemberApi {
    @GET("api/members/me")
    suspend fun getMe(): MemberDto

    @PUT("api/members/me/fcm-token")
    suspend fun updateFcmToken(@Body body: FcmTokenRequest)

    @GET("api/notifications")
    suspend fun getNotifications(): List<NotificationDto>
}
