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
    val product: SplitProductDto,
    /** 주문한 사람 수(방장도 주문해야 센다). */
    val memberCount: Int,
    val collectedCount: Int,
    /** 지금 참여하면 내는 배달비. */
    val deliveryFee: Int,
    /** yyyy-MM-dd. */
    val deliveryDate: String,
    /** 모집 마감(한국 시각, ISO-8601). */
    val closesAt: String,
    val isHost: Boolean,
    /** 내 소분 주문. 참여하지 않았으면 둘 다 null. */
    val myOrderId: Long? = null,
    val myQuantity: Int? = null,
)

/** 낱개 수와 개당 가격은 서버가 상품 값으로 정한다. */
@Serializable
data class CreateSplitRoomRequest(val title: String, val storeId: Long, val productId: Long)

/** 좌표가 둘 다 있을 때만 서버가 20km 판정을 한다. */
@Serializable
data class SplitQuoteRequest(val quantity: Int, val latitude: Double? = null, val longitude: Double? = null)

@Serializable
data class SplitQuoteResponse(
    val quantity: Int,
    val itemsAmount: Int,
    val serviceFee: Int,
    val deliveryFee: Int,
    val totalAmount: Int,
    val deliveryAvailable: Boolean = true,
    val deliveryUnavailableReason: String? = null,
)

@Serializable
data class JoinSplitRoomRequest(val quantity: Int, val address: String, val latitude: Double, val longitude: Double)

/** [quantity] 는 더할 수량이 아니라 최종 낱개 수(1개부터). */
@Serializable
data class SplitQuantityRequest(val quantity: Int)
