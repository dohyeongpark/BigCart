package com.bigcart.shopper.data.repository

import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto

/*
 * 쇼퍼 앱 저장소. 메서드는 core/network/api/ShopperApi(서버 ShopperOrderController 와 같은 경로)와 1:1.
 * 구현은 Fake*(서버 없이 모든 버튼 흐름 확인) / Remote*(Retrofit) 두 가지이고 di/ShopperRepositoryModule 바인딩만 바꾸면 교체된다.
 * 동작 메서드는 서버가 바꾼 주문을 돌려주고, 화면은 그 값을 그대로 표시한다(앱은 다음 상태를 정하지 않음).
 * 영수증 대조(A03)는 기기(receipt 패키지)가 하고, 여기서는 증빙만 올린다.
 */
interface ShopperRepository {
    suspend fun getAvailableOrders(): Result<List<ShopperOrderSummaryDto>>
    suspend fun getMyOrders(): Result<List<ShopperOrderSummaryDto>>
    suspend fun getOrder(orderId: Long): Result<ShopperOrderDetailDto>

    /** 마이 탭 프로필(GET /api/members/me). */
    suspend fun getProfile(): Result<MemberDto>

    suspend fun accept(orderId: Long): Result<ShopperOrderDetailDto>
    suspend fun arrive(orderId: Long, latitude: Double?, longitude: Double?): Result<ShopperOrderDetailDto>
    suspend fun pick(orderId: Long, orderItemId: Long): Result<ShopperOrderDetailDto>
    suspend fun soldOut(orderId: Long, orderItemId: Long): Result<ShopperOrderDetailDto>

    /** 잘라낸 영수증 이미지(JPEG)와 기기가 계산한 요약을 증빙으로 올린다. 결제 조건이 아니다. */
    suspend fun uploadReceipt(orderId: Long, image: ByteArray, matchedCount: Int?, recognizedTotal: Int?): Result<ShopperOrderDetailDto>
    suspend fun pay(orderId: Long): Result<ShopperOrderDetailDto>

    /** 회원권 인증 상태(GET /api/shoppers/membership). */
    suspend fun getMembershipStatus(): Result<MembershipStatusDto>

    /** 앱이 먼저 확인한 회원권 사진(JPEG)과 ML Kit 추출 글자를 올린다. 승인은 관리자만 한다(응답 PENDING). */
    suspend fun submitMembership(photo: ByteArray, ocrText: String): Result<MembershipStatusDto>

    suspend fun depart(orderId: Long): Result<ShopperOrderDetailDto>
    suspend fun doorDelivered(orderId: Long, photo: ByteArray): Result<ShopperOrderDetailDto>
}
