package com.bigcart.core.network.api

import com.bigcart.core.network.dto.ArriveRequest
import com.bigcart.core.network.dto.PickupVerifyRequest
import com.bigcart.core.network.dto.PickupVerifyResponse
import com.bigcart.core.network.dto.ReceiptAmountRequest
import com.bigcart.core.network.dto.ReceiptCheckDto
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

/**
 * 쇼퍼 앱 API. 동작 API 는 서버가 바꾼 주문(또는 결과)을 그대로 돌려주고, 앱은 그 값을 표시만 한다.
 * TODO(명세 9장): 동작 API 경로·요청 필드는 명세서가 없어 화면 흐름 기준으로 추정했다. 서버(B)와 대조한다.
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

    /** 영수증 사진 여러 장을 한 건으로 읽는다(A03). 대조 결과는 서버 값. */
    @Multipart
    @POST("api/shopper/orders/{orderId}/receipt")
    suspend fun recognizeReceipt(@Path("orderId") orderId: Long, @Part images: List<MultipartBody.Part>): ReceiptCheckDto

    /** 인식 금액 수정. 다시 대조한 결과를 돌려준다. */
    @POST("api/shopper/orders/{orderId}/receipt/amount")
    suspend fun correctReceiptAmount(@Path("orderId") orderId: Long, @Body body: ReceiptAmountRequest): ReceiptCheckDto

    /** 결제 완료 처리(SHOPPING → PAID). 서버가 대조 결과를 다시 확인한다. */
    @POST("api/shopper/orders/{orderId}/pay")
    suspend fun pay(@Path("orderId") orderId: Long): ShopperOrderDetailDto

    /** 배송 출발(PAID → DELIVERING). */
    @POST("api/shopper/orders/{orderId}/depart")
    suspend fun depart(@Path("orderId") orderId: Long): ShopperOrderDetailDto

    /** 문 앞 배달 완료 사진(DELIVERING → COMPLETED). */
    @Multipart
    @POST("api/shopper/orders/{orderId}/door-delivered")
    suspend fun doorDelivered(@Path("orderId") orderId: Long, @Part photo: MultipartBody.Part): ShopperOrderDetailDto

    /** 픽업존 NFC 인증. 다른 보관함 태그면 오류 코드 PICKUP_LOCKER_MISMATCH. */
    @POST("api/shopper/orders/{orderId}/pickup/verify")
    suspend fun verifyPickup(@Path("orderId") orderId: Long, @Body body: PickupVerifyRequest): PickupVerifyResponse
}
