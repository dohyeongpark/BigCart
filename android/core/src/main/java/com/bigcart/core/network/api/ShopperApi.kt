package com.bigcart.core.network.api

import com.bigcart.core.network.dto.ArriveRequest
import com.bigcart.core.network.dto.MembershipStatusDto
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
     * 회원권 사진 제출(서버 MembershipController, multipart). 앱이 ML Kit 로 뒷면·이름을 먼저 확인한 사진만 올린다.
     * 승인은 관리자 웹에서만 한다(결과만 보내는 API 는 카드 없이 승인될 수 있어 쓰지 않는다, 2026-12-17 사용자 결정).
     * 응답 status 는 PENDING. 이미 심사 중이거나 승인됐으면 INVALID_STATUS.
     * [ocrText] 는 ML Kit 로 뽑은 글자(관리자 심사 참고용). TODO(B-서버): 서버가 아직 ocrText 파트를 받지 않아 무시된다.
     *  shopper_membership 에 ocr_text 컬럼을 두고 관리자 목록에 보여 주면 된다.
     */
    @Multipart
    @POST("api/shoppers/membership")
    suspend fun submitMembership(@Part image: MultipartBody.Part, @Part("ocrText") ocrText: RequestBody): MembershipStatusDto

    /** 문 앞 배달 완료 사진(DELIVERING → COMPLETED). */
    @Multipart
    @POST("api/shopper/orders/{orderId}/door-delivered")
    suspend fun doorDelivered(@Path("orderId") orderId: Long, @Part photo: MultipartBody.Part): ShopperOrderDetailDto
}
