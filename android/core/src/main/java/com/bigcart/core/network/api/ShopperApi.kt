package com.bigcart.core.network.api

import com.bigcart.core.network.dto.ArriveRequest
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.core.network.dto.ReceiptSummaryRequest
import com.bigcart.core.network.dto.SettlementPeriod
import com.bigcart.core.network.dto.ShopperLocationRequest
import com.bigcart.core.network.dto.ShopperLocationResponse
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.core.network.dto.ShopperSettlementDto
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * 쇼퍼 앱 API. 동작 API 는 서버가 바꾼 주문(또는 결과)을 그대로 돌려주고, 앱은 그 값을 표시만 한다.
 * 경로·요청 필드는 서버 ShopperOrderController(SCRUM-50·SCRUM-36)와 명세 9장 표에 맞췄다(2026-12-15).
 */
interface ShopperApi {
    /**
     * 수락 대기 중인 주문. 오래된 주문부터 [size] 건(안 보내면 50, 최대 100).
     * [afterId] 를 보내면 그 주문보다 나중에 들어온 주문부터 준다(앞에서 받은 마지막 주문 번호).
     */
    @GET("api/shopper/orders/available")
    suspend fun getAvailableOrders(
        @Query("size") size: Int? = null,
        @Query("afterId") afterId: Long? = null,
    ): List<ShopperOrderSummaryDto>

    /**
     * 내가 맡은 주문. 진행 중인 주문을 먼저 모두 주고, 그 뒤에 끝난 주문(완료·취소)을 최근 주문부터 [size] 건(안 보내면 50, 최대 100) 준다.
     * [beforeId] 를 보내면 그 주문보다 오래된 끝난 주문만 준다(앞에서 받은 마지막 끝난 주문 번호).
     */
    @GET("api/shopper/orders")
    suspend fun getMyOrders(
        @Query("size") size: Int? = null,
        @Query("beforeId") beforeId: Long? = null,
    ): List<ShopperOrderSummaryDto>

    /** 배달비 정산 내역(서버 ShopperSettlementController, SCRUM-122). */
    @GET("api/shopper/settlements")
    suspend fun getSettlement(@Query("period") period: SettlementPeriod): ShopperSettlementDto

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
     * 영수증 요약 저장(A03, 선택). 대조는 기기가 하고, 서버는 일치 품목 수·품목별 금액·합계를 검증 없이 기록한다.
     * SHOPPING(결제 전)에서 담당 쇼퍼만, itemPrices 키는 PICKED 품목만 받는다. 다시 보내면 통째로 덮어쓴다. 바뀐 주문 상세를 돌려준다.
     */
    @POST("api/shopper/orders/{orderId}/receipt")
    suspend fun saveReceiptSummary(@Path("orderId") orderId: Long, @Body body: ReceiptSummaryRequest): ShopperOrderDetailDto

    /** 결제 완료 처리(SHOPPING → PAID). 대기 품목이 남았으면 ITEMS_PENDING. 영수증은 결제 조건이 아니다. */
    @POST("api/shopper/orders/{orderId}/pay")
    suspend fun pay(@Path("orderId") orderId: Long): ShopperOrderDetailDto

    /** 배송 출발(PAID → DELIVERING). */
    @POST("api/shopper/orders/{orderId}/depart")
    suspend fun depart(@Path("orderId") orderId: Long): ShopperOrderDetailDto

    /**
     * 배송 중 내 위치 보내기(서버 ShopperLocationController, 2026-12-23). 배송 중에 10초마다 부른다.
     * 서버는 고객 주문 상세의 배달 현황(몇 % 왔는지) 계산에만 쓰고 좌표를 고객에게 주지 않는다.
     */
    @POST("api/shopper/location")
    suspend fun reportLocation(@Body body: ShopperLocationRequest): ShopperLocationResponse

    /** 내 회원권 인증 상태(서버 MembershipController). */
    @GET("api/shoppers/membership")
    suspend fun getMembershipStatus(): MembershipStatusDto

    /**
     * 회원권 사진 제출(서버 MembershipController, multipart). 앱이 ML Kit 로 뒷면·이름을 먼저 확인한 사진만 올린다.
     * 승인은 관리자 웹에서만 한다(결과만 보내는 API 는 카드 없이 승인될 수 있어 쓰지 않는다, 2026-12-17 사용자 결정).
     * 파트는 image 하나(10MB 이하). ML Kit 로 뽑은 글자는 기기 안에서 확인에만 쓰고 보내지 않는다(2026-12-17 사용자 결정).
     * 응답 status 는 PENDING. 승인이 유효한 동안 낸 것(만료 전 갱신, 취소 예정에 다시 제출)이면 APPROVED 이고 renewal.status 가 PENDING 이다.
     * 이미 심사 중이거나 아직 갱신할 수 없으면(상태 응답의 canSubmit 이 false) INVALID_STATUS, 전체 심사 대기가 가득 차면 MEMBERSHIP_REVIEW_BUSY(503).
     * 서버는 JPEG·PNG 만 받고 긴 변 1600px JPEG 로 다시 만들어 저장한다.
     */
    @Multipart
    @POST("api/shoppers/membership")
    suspend fun submitMembership(@Part image: MultipartBody.Part): MembershipStatusDto

    /** 문 앞 배달 완료 사진(DELIVERING → COMPLETED). */
    @Multipart
    @POST("api/shopper/orders/{orderId}/door-delivered")
    suspend fun doorDelivered(@Path("orderId") orderId: Long, @Part photo: MultipartBody.Part): ShopperOrderDetailDto
}
