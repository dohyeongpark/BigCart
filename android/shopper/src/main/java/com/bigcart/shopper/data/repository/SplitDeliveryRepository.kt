package com.bigcart.shopper.data.repository

import com.bigcart.core.model.OrderStatus

/*
 * 배달 탭 "소분 구매"에 보여 줄 모델. 고객 앱의 소분 구매 방(여러 사람이 묶음 상품을 나눠 사는 방) 하나가 배달 묶음 하나이고,
 * 참여자마다 배송지·수량이 다르다.
 * 서버는 쇼퍼 주문 API 응답의 splitRoom 으로 준다(docs/BigCart 소분 구매 서버 작업.md).
 */

/** 소분 구매 방 하나의 배달. [status] 는 서버가 준 값을 표시만 한다(PAID = 출발 전, DELIVERING = 배송 중). */
data class SplitDelivery(
    val roomId: Long,
    val title: String,
    val storeName: String,
    /** 나눠 담을 상품들의 이름(규격 포함). 예) "매운라면 250 × 12". */
    val products: List<String>,
    val status: OrderStatus,
    /** 배송할 순서. 서버가 매장에서 가까운 순으로 정해 주고, 앱은 받은 순서대로 보여 주기만 한다. */
    val stops: List<SplitDeliveryStop>,
    /** 방의 배송일(yyyy-MM-dd). 소분 구매는 시간을 정하지 않는다. */
    val deliveryDate: String? = null,
) {
    /** 지금 배달할 곳. 출발 전이거나 다 배달했으면 null. */
    val currentStop: SplitDeliveryStop? get() = if (status == OrderStatus.DELIVERING) stops.firstOrNull { !it.delivered } else null
}

/** 한 사람에게 나눠 줄 상품과 낱개 수. */
data class SplitDeliveryItem(val productName: String, val quantity: Int)

/** 참여자 한 명의 배송지. [customerName] 은 서버가 이미 가린 표시 이름. 배달을 마친 곳은 [address] 가 동네까지만 온다. */
data class SplitDeliveryStop(
    val orderId: Long,
    val customerName: String,
    val address: String,
    /** 이 참여자에게 나눠 줄 것. */
    val items: List<SplitDeliveryItem>,
    /** 매장에서 배송지까지 직선 거리(m, 서버 계산). 배달을 마친 곳은 서버가 주지 않아 null. */
    val distanceFromStoreM: Int?,
    /** 문 앞 사진 인증을 마쳤다. */
    val delivered: Boolean = false,
)

interface SplitDeliveryRepository {
    /** 출발 전이거나 배송 중인 방. 모두 배달한 방은 빠진다. */
    suspend fun getDeliveries(): Result<List<SplitDelivery>>
    /** 배송 출발. 방의 주문 하나([orderId])로 요청하면 서버가 방 전체를 출발시킨다. */
    suspend fun depart(roomId: Long, orderId: Long): Result<SplitDelivery>
    /** 배송지 한 곳의 문 앞 사진 인증. 마지막 배송지면 방이 배달 완료(COMPLETED)가 된다. */
    suspend fun doorDelivered(roomId: Long, orderId: Long, photo: ByteArray): Result<SplitDelivery>
}
