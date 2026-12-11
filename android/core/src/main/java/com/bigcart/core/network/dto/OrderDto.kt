package com.bigcart.core.network.dto

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.model.ReceiveType
import kotlinx.serialization.Serializable

@Serializable
data class OrderItemRequest(
    val productId: Long,
    val quantity: Int,
)

@Serializable
data class QuoteRequest(
    val storeId: Long,
    val receiveType: ReceiveType,
    val items: List<OrderItemRequest>,
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val lockerId: Long? = null,
)

/**
 * POST /api/orders/quote 응답. 금액은 전부 서버가 계산한 값이며 앱은 표시만 한다.
 * TODO(명세 9장): 필드명 확인. 배송 가능 여부(20km)를 서버가 주는지 확인.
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
    val receiveType: ReceiveType,
    val items: List<OrderItemRequest>,
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val lockerId: Long? = null,
    val requestNote: String? = null,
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
)

@Serializable
data class OrderDetailDto(
    val id: Long,
    val storeName: String,
    val status: OrderStatus,
    val receiveType: ReceiveType,
    val shopperName: String? = null,
    val shopperPhone: String? = null,
    val items: List<OrderItemDto>,
    val itemsAmount: Int,
    val serviceFee: Int,
    val deliveryFee: Int,
    val refundAmount: Int = 0,
    val totalAmount: Int,
    val address: String? = null,
    val lockerName: String? = null,
    val createdAt: String,
)

@Serializable
data class OrderItemDto(
    val productId: Long,
    val name: String,
    val quantity: Int,
    val price: Int,
    val status: ItemStatus,
)
