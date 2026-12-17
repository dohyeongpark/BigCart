package com.bigcart.core.network.api

import com.bigcart.core.network.dto.ArriveRequest
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.core.network.dto.MembershipVerifyRequest
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

/**
 * 쇼퍼 앱 API. 동작 API 는 서버가 바꾼 주문(또는 결과)을 그대로 돌려주고, 앱은 그 값을 표시만 한다.
 * 경로·요청 필드는 서버 ShopperOrderController(SCRUM-50·SCRUM-36)와 명세 9장 표에 맞췄다(2026-12-15).
 */
interface ShopperApi {
    /** 수락 대기 중인 주문(내 매장 기준). */
    @GET("api/shopper/orders/available")
    suspend fun getAvailableOrders(): List<ShopperOrderSummaryDto>

    /** 내가 맡은 주문. */
    @GET("api/shopper/orders")
    suspend fun getMyOrders(): List<ShopperOrderSummaryDto>

    @GET("api/shopper/orders/{orderId}")
    suspend fun getOrder(@Path("orderId") orderId: Long): ShopperOrderDetailDto

    /** 주문 수락(PLACED → ASSIGNED). */
    @POST("api/shopper/orders/{orderId}/accept")
    suspend fun accept(@Path("orderId") orderId: Long): ShopperOrderDetailDto

    /** 매장 도착. 위치는 서버가 매장 반경 안인지 판단한다(ASSIGNED → SHOPPING). */
    @POST("api/shopper/orders/{orderId}/arrive")
    suspend fun arrive(@Path("orderId") orderId: Long, @Body body: ArriveRequest): ShopperOrderDetailDto

    @POST("api/shopper/orders/{orderId}/items/{orderItemId}/pick")
    suspend fun pick(@Path("orderId") orderId: Long, @Path("orderItemId") orderItemId: Long): ShopperOrderDetailDto

    /** 품절 처리. 고객 알림·환불액 계산은 서버가 한다. */
    @POST("api/shopper/orders/{orderId}/items/{orderItemId}/sold-out")
    suspend fun soldOut(@Path("orderId") orderId: Long, @Path("orderItemId") orderItemId: Long): ShopperOrderDetailDto

    /**
     * 영수증 증빙 업로드(A03, 선택). 대조는 기기가 하고, 서버는 잘라낸 이미지를 저장하고 요약 숫자를 검증 없이 기록한다.
     * 파트 이름은 image. [matchedCount]·[recognizedTotal] 은 null 이면 보내지 않는다. 바뀐 주문 상세를 돌려준다.
     */
    @Multipart
    @POST("api/shopper/orders/{orderId}/receipt")
    suspend fun uploadReceipt(
        @Path("orderId") orderId: Long,
        @Part image: MultipartBody.Part,
        @Part("matchedCount") matchedCount: RequestBody?,
        @Part("recognizedTotal") recognizedTotal: RequestBody?,
    ): ShopperOrderDetailDto

    /** 결제 완료 처리(SHOPPING → PAID). 대기 품목이 남았으면 ITEMS_PENDING. 영수증은 결제 조건이 아니다. */
    @POST("api/shopper/orders/{orderId}/pay")
    suspend fun pay(@Path("orderId") orderId: Long): ShopperOrderDetailDto

    /** 배송 출발(PAID → DELIVERING). */
    @POST("api/shopper/orders/{orderId}/depart")
    suspend fun depart(@Path("orderId") orderId: Long): ShopperOrderDetailDto

    /** 내 회원권 인증 상태(서버 MembershipController). */
    @GET("api/shoppers/membership")
    suspend fun getMembershipStatus(): MembershipStatusDto

    /**
     * 회원권 기기 인증 결과 제출. 사진은 보내지 않는다(회원권 정보 미저장, 2026-12-16 사용자 결정).
     * TODO(B-서버): 지금 서버는 POST /api/shoppers/membership(사진 multipart) 만 있다. 사진 없이 결과만 받는 이 API 와
     *  인증 유효기간 1년(validUntil) 처리, 만료 시 쇼퍼 기능 제한이 필요하다. TODO(명세 9장) 경로 추정.
     */
    @POST("api/shoppers/membership/verify")
    suspend fun verifyMembership(@Body body: MembershipVerifyRequest): MembershipStatusDto

    /** 문 앞 배달 완료 사진(DELIVERING → COMPLETED). */
    @Multipart
    @POST("api/shopper/orders/{orderId}/door-delivered")
    suspend fun doorDelivered(@Path("orderId") orderId: Long, @Part photo: MultipartBody.Part): ShopperOrderDetailDto
}
