package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

/*
 * 소분 구매 DTO(서버 splitroom/dto, 2026-12-22 대조). 개당 가격·금액·배송일·마감은 모두 서버가 정하고 앱은 표시만 한다.
 */

/** 방 상태. OPEN 모집 중(closesAt 이 지났으면 모집 끝) / FULL 다 참 / CANCELED 닫힘. */
@Serializable
enum class SplitRoomStatus { OPEN, FULL, CANCELED }

@Serializable
data class SplitStoreDto(val id: Long, val name: String)

/** 나눌 묶음 상품. [bundleCount] 는 묶음을 나누는 낱개 수. */
@Serializable
data class SplitProductDto(
    val id: Long,
    val name: String,
    /** 묶음 규격. 예: "120g x 30개". */
    val spec: String = "",
    val imageUrl: String? = null,
    val bundlePrice: Int,
    val bundleCount: Int,
    val unitPrice: Int,
)

@Serializable
data class SplitRoomDto(
    val id: Long,
    val title: String,
    val status: SplitRoomStatus,
    val store: SplitStoreDto,
    /** 나눠 사는 묶음 상품(1~5개, 방장이 고른 순서). 모든 상품이 다 차야 FULL 이 된다. */
    val products: List<SplitRoomProductDto>,
    /** 주문한 사람 수(방장도 주문해야 센다). */
    val memberCount: Int,
    /** 지금 참여하면 내는 배달비. */
    val deliveryFee: Int,
    /** yyyy-MM-dd. */
    val deliveryDate: String,
    /** 모집 마감(한국 시각, ISO-8601). */
    val closesAt: String,
    val isHost: Boolean,
    /** 내 소분 주문. 참여하지 않았으면 null. */
    val myOrderId: Long? = null,
)

/** 방의 상품 하나. [collectedCount] 는 모인 낱개 수, [myQuantity] 는 내가 고른 낱개 수(고르지 않았으면 0). */
@Serializable
data class SplitRoomProductDto(val product: SplitProductDto, val collectedCount: Int, val myQuantity: Int = 0)

/** 낱개 수와 개당 가격은 서버가 상품 값으로 정한다. */
@Serializable
data class CreateSplitRoomRequest(val title: String, val storeId: Long, val productIds: List<Long>)

/** 고른 상품과 낱개 수(1개부터). 고르지 않은 상품은 보내지 않는다. */
@Serializable
data class SplitItemRequest(val productId: Long, val quantity: Int)

/** 좌표가 둘 다 있을 때만 서버가 20km 판정을 한다. */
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
    /** 결제 버튼을 누를 때 화면에 보이던 결제 금액(금액 확인의 totalAmount). 서버가 계산한 금액과 다르면 ORDER_AMOUNT_CHANGED 로 거절한다. */
    val expectedAmount: Int? = null,
)

/** 더할 수량이 아니라 최종 낱개 수. 뺀 상품은 사지 않는 것이 된다. */
@Serializable
data class ChangeSplitItemsRequest(val items: List<SplitItemRequest>)
