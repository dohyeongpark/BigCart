package com.bigcart.shopper.data.repository

import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.PickupVerifyResponse
import com.bigcart.core.network.dto.ReceiptCheckDto
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto

/*
 * 쇼퍼 앱 저장소. 메서드는 core/network/api/ShopperApi 와 1:1 (경로는 추정, TODO(명세 9장)).
 * 구현은 Fake*(서버 없이 모든 버튼 흐름 확인) / Remote*(Retrofit) 두 가지이고 di/ShopperRepositoryModule 바인딩만 바꾸면 교체된다.
 * 동작 메서드는 서버가 바꾼 주문(또는 결과)을 돌려주고, 화면은 그 값을 그대로 표시한다(앱은 다음 상태를 정하지 않음).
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

    /** 영수증 사진(JPEG 바이트, 위→아래 순서)을 한 건으로 읽는다. */
    suspend fun recognizeReceipt(orderId: Long, images: List<ByteArray>): Result<ReceiptCheckDto>
    suspend fun correctReceiptAmount(orderId: Long, orderItemId: Long, amount: Int): Result<ReceiptCheckDto>
    suspend fun pay(orderId: Long): Result<ShopperOrderDetailDto>

    suspend fun depart(orderId: Long): Result<ShopperOrderDetailDto>
    suspend fun doorDelivered(orderId: Long, photo: ByteArray): Result<ShopperOrderDetailDto>
    suspend fun verifyPickup(orderId: Long, tagUid: String): Result<PickupVerifyResponse>
}
