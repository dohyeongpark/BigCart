package com.bigcart.core.network.api

import com.bigcart.core.network.dto.FcmTokenRequest
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NicknameRequest
import com.bigcart.core.network.dto.NotificationDto
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.Path

interface MemberApi {
    @GET("api/members/me")
    suspend fun getMe(): MemberDto

    /** 닉네임 변경. 2~20자가 아니면 INVALID_INPUT, 비속어면 NICKNAME_NOT_ALLOWED, 겹치면 NICKNAME_DUPLICATED. */
    @PUT("api/members/me/nickname")
    suspend fun updateNickname(@Body body: NicknameRequest)

    @PUT("api/members/me/fcm-token")
    suspend fun updateFcmToken(@Body body: FcmTokenRequest)

    @GET("api/notifications")
    suspend fun getNotifications(): List<NotificationDto>

    /** 내 알림 삭제(204). 없거나 남의 알림, 이미 지운 알림이면 NOT_FOUND. */
    @DELETE("api/notifications/{id}")
    suspend fun deleteNotification(@Path("id") id: Long)
}
