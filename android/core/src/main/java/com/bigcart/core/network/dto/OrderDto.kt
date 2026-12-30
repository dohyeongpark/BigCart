package com.bigcart.core.network.dto

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import kotlinx.serialization.Serializable

@Serializable
data class OrderItemRequest(
    val productId: Long,
    val quantity: Int,
)

@Serializable
data class QuoteRequest(
    val storeId: Long,
    val items: List<OrderItemRequest>,
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

/**
 * POST /api/orders/quote 응답. 금액은 전부 서버가 계산한 값이며 앱은 표시만 한다.
 * 배송지 좌표가 있으면 서버가 20km 판정을 해서 deliveryAvailable·deliveryUnavailableReason 을 준다.
 */
@Serializable
data class QuoteResponse(
    val itemsAmount: Int,
    val serviceFee: Int,
    val deliveryFee: Int,
    val totalAmount: Int,
    val deliveryAvailable: Boolean = true,
    val deliveryUnavailableReason: String? = null,
)

@Serializable
data class CreateOrderRequest(
    val storeId: Long,
    val items: List<OrderItemRequest>,
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val requestNote: String? = null,
    /** 배송 날짜(yyyy-MM-dd). [deliveryTime] 과 둘 다 보내거나 둘 다 뺀다. */
    val deliveryDate: String? = null,
    /** 고객이 고른 희망 배송 시간(HH:mm). 오전 11시~오후 8시 정각. 3시간도 안 남았으면 DELIVERY_SLOT_CLOSED. */
    val deliveryTime: String? = null,
    /** 고객이 주문서에서 본 결제 예정 금액(견적의 totalAmount). 서버가 계산한 금액과 다르면 ORDER_AMOUNT_CHANGED 로 거절한다. */
    val expectedAmount: Int? = null,
    /** 주문서마다 만드는 값(UUID, 64자 이하). 같은 값으로 다시 보내면 서버가 새로 만들지 않고 처음 만든 주문 번호를 돌려준다. */
    val clientOrderKey: String? = null,
)

@Serializable
data class CreateOrderResponse(
    val orderId: Long,
)

@Serializable
data class OrderSummaryDto(
    val id: Long,
    val storeName: String,
    val status: OrderStatus,
    val totalAmount: Int,
    val createdAt: String,
    val itemCount: Int,
    /** 배송 날짜(yyyy-MM-dd). 고르지 않은 일반 주문은 null. */
    val deliveryDate: String? = null,
    /** 고객이 고른 희망 배송 시간(HH:mm). 소분 주문은 날짜만 있고 null. 시간대(slotId)를 주던 이전 서버의 응답에서도 null. */
    val deliveryTime: String? = null,
    /** 소분 주문이면 그 방, 일반 주문은 null. */
    val splitRoom: OrderSplitRoomDto? = null,
)

@Serializable
data class OrderDetailDto(
    val id: Long,
    val storeName: String,
    val status: OrderStatus,
    /** 담당 쇼퍼의 표시 이름. 서버가 닉네임, 없으면 가린 실명("이○○")으로 준다(2026-12-28). 다시 가리지 않는다. 배정 전이면 null. */
    val shopperName: String? = null,
    /** 담당 쇼퍼 전화번호. 쇼퍼가 맡아 일하는 동안(배정~배송 중)에만 오고 배정 전·수령 완료·취소면 null. */
    val shopperPhone: String? = null,
    val items: List<OrderItemDto>,
    val itemsAmount: Int,
    val serviceFee: Int,
    val deliveryFee: Int,
    val refundAmount: Int = 0,
    val totalAmount: Int,
    val address: String? = null,
    val createdAt: String,
    val requestNote: String? = null,
    /** 주문 때 모의 승인한 결제 예정 금액. */
    val approvedAmount: Int = 0,
    /** 상태가 바뀐 시각(오래된 것부터). 진행 바 아래 시각 표시에 쓴다. */
    val history: List<OrderStatusHistoryDto> = emptyList(),
    /** 배송 날짜(yyyy-MM-dd). 고르지 않은 일반 주문은 null. */
    val deliveryDate: String? = null,
    /** 고객이 고른 희망 배송 시간(HH:mm). 소분 주문은 날짜만 있고 null. 시간대(slotId)를 주던 이전 서버의 응답에서도 null. */
    val deliveryTime: String? = null,
    /** 소분 주문이면 그 방, 일반 주문은 null. */
    val splitRoom: OrderSplitRoomDto? = null,
    /** 배송 중(DELIVERING)일 때의 배달 현황. 그 밖의 상태이거나 이전 서버면 null. */
    val delivery: OrderDeliveryDto? = null,
)

/**
 * 배송 중인 주문의 배달 현황(서버 OrderDeliveryDto, 2026-12-23). 매장이 0, 내 문 앞이 100 인 막대 위의 위치를 서버가 정하고 앱은 그대로 그린다.
 * 쇼퍼의 좌표, 그리고 소분 주문에서 먼저 받는 다른 고객이 누구이고 어디 사는지는 오지 않는다.
 */
@Serializable
data class OrderDeliveryDto(
    /** 쇼퍼의 위치 0~99. */
    val progressPercent: Int,
    /** 쇼퍼 앱이 보낸 위치가 방금 것이 아니라 서버가 시간으로 추정했으면 true. */
    val estimated: Boolean = true,
    /** 프로필 사진 경로(/uploads/profile/파일명). 없으면 null. */
    val shopperProfileImageUrl: String? = null,
    val myProfileImageUrl: String? = null,
    /** 쇼퍼가 나보다 먼저 들를 배송지 가운데 아직 배달하지 않은 곳의 수(소분 주문). 일반 주문이거나 내 차례면 0. */
    val remainingStopsBeforeMe: Int = 0,
)

/** 고객 주문에 붙는 소분 방. 방이 차기를 기다리는 주문은 PLACED 이고 [status] 가 OPEN 이다. */
@Serializable
data class OrderSplitRoomDto(
    val roomId: Long,
    val title: String,
    val status: SplitRoomStatus,
    /** 모인 낱개 수와 다 모여야 하는 낱개 수. 상품이 여러 개면 모든 상품의 합이다. */
    val collectedCount: Int,
    val totalCount: Int,
)

@Serializable
data class OrderStatusHistoryDto(
    val status: OrderStatus,
    /** ISO-8601 로컬 시각(예: 2026-12-14T13:05:00). */
    val changedAt: String,
)

@Serializable
data class OrderItemDto(
    val productId: Long,
    val name: String,
    val quantity: Int,
    val price: Int,
    val status: ItemStatus,
    /** 상품평을 쓸 때 보내는 주문 품목 id(서버 order_item.id). */
    val orderItemId: Long? = null,
    /** 이 품목에 쓴 상품평 id. 아직 안 썼으면 null. */
    val reviewId: Long? = null,
    /** 상품 사진 주소(서버 product.image). 서버가 안 주거나 없으면 null 이고 화면은 아이콘을 그린다. */
    val imageUrl: String? = null,
    /** 상품평을 쓸 수 있는 마지막 날(예: 2026-12-28). 받은 품목이 아니면 null. 이미 쓴 품목에도 온다. */
    val reviewableUntil: String? = null,
    /**
     * 지금 상품평을 쓸 수 있는지(받았고, 아직 안 썼고, 기한 안). 서버가 정한 값을 그대로 쓰고 앱은 날짜를 비교하지 않는다.
     * 이 값을 주지 않는 옛 서버에서는 null 이고, 그때는 기한이 없던 때처럼 버튼을 보여 준다.
     */
    val reviewable: Boolean? = null,
)
