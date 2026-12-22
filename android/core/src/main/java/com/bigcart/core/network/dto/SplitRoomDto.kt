package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

/*
 * 소분 구매 방 DTO. 서버 splitroom/dto 의 같은 이름 record 와 맞췄다(2026-12-22).
 * 금액·낱개 수·상태는 전부 서버 값이며 앱은 표시만 한다.
 */

/** OPEN 모집 중, FULL 모집 완료(더는 참여·수량 수정·나가기를 할 수 없다), CANCELED 닫힌 방. */
enum class SplitRoomStatus { OPEN, FULL, CANCELED }

/** GET /api/split-rooms/products 의 한 줄. [unitPrice] 는 묶음 가격 ÷ 낱개 수를 100원 단위로 올린 값. */
@Serializable
data class SplitProductDto(
    val id: Long,
    val name: String,
    /** 묶음 규격. 예: 120g x 30개 */
    val spec: String,
    val imageUrl: String? = null,
    val bundlePrice: Int,
    val bundleCount: Int,
    val unitPrice: Int,
)

@Serializable
data class SplitStoreDto(val id: Long, val name: String)

@Serializable
data class SplitRoomDto(
    val id: Long,
    val title: String,
    val status: SplitRoomStatus,
    val store: SplitStoreDto,
    /** 나눠 사는 묶음 상품(1~5개). 모든 상품이 다 차야 FULL 이 된다. */
    val products: List<SplitRoomProductDto>,
    val memberCount: Int,
    /** 지금 참여하면 내는 배달비. 이미 낸 금액은 주문 상세에 있다. */
    val deliveryFee: Int,
    /** yyyy-MM-dd */
    val deliveryDate: String,
    /** 모집 마감 시각. */
    val closesAt: String,
    val isHost: Boolean,
    /** 참여하지 않았으면 null. */
    val myOrderId: Long? = null,
)

/** 방의 상품 하나. [collectedCount] 는 모인 낱개 수, [myQuantity] 는 내가 고른 낱개 수(고르지 않았으면 0). */
@Serializable
data class SplitRoomProductDto(val product: SplitProductDto, val collectedCount: Int, val myQuantity: Int = 0)

@Serializable
data class CreateSplitRoomRequest(val title: String, val storeId: Long, val productIds: List<Long>)

/** 고른 상품과 낱개 수(1부터). 고르지 않은 상품은 보내지 않는다. */
@Serializable
data class SplitItemRequest(val productId: Long, val quantity: Int)

/** 좌표가 있을 때만 서버가 20km 판정을 한다. */
@Serializable
data class SplitQuoteRequest(val items: List<SplitItemRequest>, val latitude: Double? = null, val longitude: Double? = null)

@Serializable
data class SplitQuoteItemDto(val productId: Long, val quantity: Int, val unitPrice: Int, val amount: Int)

@Serializable
data class SplitQuoteResponse(
    val items: List<SplitQuoteItemDto>,
    val itemsAmount: Int,
    val serviceFee: Int,
    val deliveryFee: Int,
    val totalAmount: Int,
    val deliveryAvailable: Boolean = true,
    val deliveryUnavailableReason: String? = null,
)

@Serializable
data class JoinSplitRoomRequest(
    val items: List<SplitItemRequest>,
    val address: String,
    val latitude: Double,
    val longitude: Double,
)

/** 더할 수량이 아니라 최종 낱개 수. 뺀 상품은 사지 않는 것이 된다. */
@Serializable
data class ChangeSplitItemsRequest(val items: List<SplitItemRequest>)
