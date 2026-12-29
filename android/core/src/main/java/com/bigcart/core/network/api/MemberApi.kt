package com.bigcart.core.network.api

import com.bigcart.core.network.dto.FcmTokenRequest
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.MemberUpdateRequest
import com.bigcart.core.network.dto.NicknameRequest
import com.bigcart.core.network.dto.NotificationDto
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path

interface MemberApi {
    @GET("api/members/me")
    suspend fun getMe(): MemberDto

    /** 내 정보 수정(이름·휴대폰 번호). 형식이 맞지 않으면 INVALID_INPUT. 바뀐 내 정보를 돌려준다. */
    @PUT("api/members/me")
    suspend fun updateMe(@Body body: MemberUpdateRequest): MemberDto

    /** 닉네임 변경. 2~20자가 아니거나 쓸 수 없는 글자가 있으면 INVALID_INPUT, 비속어면 NICKNAME_NOT_ALLOWED, 겹치면 NICKNAME_DUPLICATED. */
    @PUT("api/members/me/nickname")
    suspend fun updateNickname(@Body body: NicknameRequest)

    /**
     * 프로필 사진 올리기·바꾸기(파트 이름 image). JPG·PNG 가 아니거나 2MB 를 넘으면 INVALID_INPUT. 바뀐 내 정보를 돌려준다.
     * 서버는 받은 사진을 긴 변 720px 이하의 JPG 로 다시 만들어 저장한다.
     */
    @Multipart
    @PUT("api/members/me/profile-image")
    suspend fun updateProfileImage(@Part image: MultipartBody.Part): MemberDto

    @PUT("api/members/me/fcm-token")
    suspend fun updateFcmToken(@Body body: FcmTokenRequest)

    @GET("api/notifications")
    suspend fun getNotifications(): List<NotificationDto>

    @POST("api/notifications/read-all")
    suspend fun markAllNotificationsRead()

    /** 내 알림 한 건 삭제(204). 없거나 남의 알림이면 NOT_FOUND. */
    @DELETE("api/notifications/{notificationId}")
    suspend fun deleteNotification(@Path("notificationId") notificationId: Long)
}
