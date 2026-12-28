package com.bigcart.shopper.data.repository

import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.ReceiptSummaryRequest
import com.bigcart.core.network.dto.SettlementPeriod
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.core.network.dto.ShopperSettlementDto

/*
 * 쇼퍼 앱 저장소. 메서드는 core/network/api/ShopperApi(서버 ShopperOrderController 와 같은 경로)와 1:1.
 * 구현은 Fake*(서버 없이 모든 버튼 흐름 확인) / Remote*(Retrofit) 두 가지이고 di/ShopperRepositoryModule 바인딩만 바꾸면 교체된다.
 * 동작 메서드는 서버가 바꾼 주문을 돌려주고, 화면은 그 값을 그대로 표시한다(앱은 다음 상태를 정하지 않음).
 * 영수증 대조(A03)는 기기(receipt 패키지)가 하고, 여기서는 그 요약 숫자만 올린다(사진은 보내지 않는다).
 */
/** 쇼퍼 주문 목록을 한 번에 받는 건수. 서버의 기본값과 같다. */
const val SHOPPER_ORDER_PAGE_SIZE = 50

interface ShopperRepository {
    /** 수락 대기 주문의 첫 묶음. 오래된 주문부터 [SHOPPER_ORDER_PAGE_SIZE] 건. */
    suspend fun getAvailableOrders(): Result<List<ShopperOrderSummaryDto>>

    /** [afterId] 주문보다 나중에 들어온 수락 대기 주문 묶음. 목록 끝에서 이어 붙일 때 쓴다. */
    suspend fun getAvailableOrdersAfter(afterId: Long): Result<List<ShopperOrderSummaryDto>> = Result.success(emptyList())

    /** 내가 맡은 주문의 첫 묶음. 진행 중인 주문 전부 + 끝난 주문(완료·취소) 최근 [SHOPPER_ORDER_PAGE_SIZE] 건. */
    suspend fun getMyOrders(): Result<List<ShopperOrderSummaryDto>>

    /** [beforeId] 주문보다 오래된 끝난 주문 묶음. 진행 중인 주문은 다시 오지 않는다. */
    suspend fun getMyOrdersBefore(beforeId: Long): Result<List<ShopperOrderSummaryDto>> = Result.success(emptyList())
    suspend fun getOrder(orderId: Long): Result<ShopperOrderDetailDto>

    /** 배달비 정산 내역(GET /api/shopper/settlements). */
    suspend fun getSettlement(period: SettlementPeriod): Result<ShopperSettlementDto>

    /** 마이 탭 프로필(GET /api/members/me). */
    suspend fun getProfile(): Result<MemberDto>

    /**
     * 프로필 사진 바꾸기(PUT /api/members/me/profile-image). [jpeg] 는 줄여 둔 JPEG 이고, 바뀐 내 정보를 돌려준다.
     * 기본 구현은 이 기능을 쓰지 않는 테스트용 가짜를 위한 것이다.
     */
    suspend fun updateProfileImage(jpeg: ByteArray): Result<MemberDto> =
        Result.failure(UnsupportedOperationException("updateProfileImage"))

    /** 상단 종 버튼의 안 읽음 점(GET /api/notifications). 알림함 화면은 고객과 같은 화면을 쓴다. */
    suspend fun getNotifications(): Result<List<NotificationDto>>

    suspend fun accept(orderId: Long): Result<ShopperOrderDetailDto>
    suspend fun arrive(orderId: Long, latitude: Double?, longitude: Double?): Result<ShopperOrderDetailDto>
    suspend fun pick(orderId: Long, orderItemId: Long): Result<ShopperOrderDetailDto>
    suspend fun soldOut(orderId: Long, orderItemId: Long): Result<ShopperOrderDetailDto>

    /** 기기가 대조한 영수증 요약(일치 품목 수·품목별 금액·합계)을 저장한다. 다시 보내면 덮어쓴다. 결제 조건이 아니다. */
    suspend fun saveReceiptSummary(orderId: Long, summary: ReceiptSummaryRequest): Result<ShopperOrderDetailDto>
    suspend fun pay(orderId: Long): Result<ShopperOrderDetailDto>

    /** 회원권 인증 상태(GET /api/shoppers/membership). */
    suspend fun getMembershipStatus(): Result<MembershipStatusDto>

    /** 앱이 먼저 확인한 회원권 사진(JPEG)만 올린다. 추출 글자는 보내지 않는다. 승인은 관리자만 한다(응답 PENDING). */
    suspend fun submitMembership(photo: ByteArray): Result<MembershipStatusDto>

    suspend fun depart(orderId: Long): Result<ShopperOrderDetailDto>
    suspend fun doorDelivered(orderId: Long, photo: ByteArray): Result<ShopperOrderDetailDto>

    /**
     * 배송 중 내 위치 보내기(POST /api/shopper/location). 위치를 못 얻었으면 둘 다 null.
     * 서버가 돌려준 "배송 중인 주문이 있는지"를 그대로 준다. false 면 보내기를 멈춘다(판단은 서버).
     * 서버는 이 위치를 고객의 배달 현황 계산에만 쓴다.
     */
    suspend fun reportLocation(latitude: Double?, longitude: Double?): Result<Boolean>
}
