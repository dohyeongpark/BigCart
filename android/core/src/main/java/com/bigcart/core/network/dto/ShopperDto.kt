package com.bigcart.core.network.dto

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.model.ReceiveType
import kotlinx.serialization.Serializable

/*
 * 쇼퍼 앱 DTO. 상태(status)·금액은 전부 서버 값이며 앱은 표시만 한다.
 * 동작 API(수락·담음·품절·영수증·배송·NFC 인증)의 요청·응답도 여기 둔다. 서버 구현은 B(TODO(B-서버)).
 * TODO(명세 9장): 경로·필드명은 명세서 9장 쇼퍼 API 표와 대조한다(현재는 기획서 화면 기준 추정).
 */

/** GET /api/shopper/orders/available, GET /api/shopper/orders 의 목록 항목. */
@Serializable
data class ShopperOrderSummaryDto(
    val id: Long,
    val storeName: String,
    val status: OrderStatus,
    val receiveType: ReceiveType,
    /** 원본 이름. 화면에서는 NameMasker 로 가려서 보여 준다. */
    val customerName: String,
    val itemCount: Int,
    val createdAt: String,
    /** 배송지 동네(예: "대구 수성구") 또는 픽업존 이름. */
    val destination: String? = null,
)

/** GET /api/shopper/orders/{orderId} 및 쇼퍼 동작 API 들의 응답(바뀐 주문 전체). */
@Serializable
data class ShopperOrderDetailDto(
    val id: Long,
    val storeName: String,
    val status: OrderStatus,
    val receiveType: ReceiveType,
    val customerName: String,
    val customerPhone: String? = null,
    val address: String? = null,
    val lockerName: String? = null,
    val lockerAddress: String? = null,
    val requestNote: String? = null,
    /** 매장 도착(GPS 확인) 시각. null 이면 아직 도착 전. */
    val arrivedAt: String? = null,
    val items: List<ShopperOrderItemDto>,
    /** 주문 당시 상품 금액(서버 계산). */
    val itemsAmount: Int,
    /** 품절 환불액(서버 계산). */
    val refundAmount: Int = 0,
    /** 결제 완료 후 실제 결제 금액(서버 계산). 결제 전에는 null. */
    val paidAmount: Int? = null,
    val paidAt: String? = null,
    val completedAt: String? = null,
    val createdAt: String,
)

@Serializable
data class ShopperOrderItemDto(
    val orderItemId: Long,
    val productId: Long,
    val name: String,
    val quantity: Int,
    val price: Int,
    /** 매장 구역(예: "냉장 · 유제품 구역"). 기획서 화면처럼 구역별로 묶어 보여 준다. */
    val zone: String,
    val status: ItemStatus,
)

/** 픽업존 NFC 인증 완료 시트(기획서 ⑥)에 보여 줄 값. */
@Serializable
data class PickupVerifyResponse(
    val orderId: Long,
    val lockerName: String,
    val customerName: String,
    val verifiedAt: String,
)

/** POST .../pickup/verify. 보관함 NFC 태그 UID(16진수 대문자). */
@Serializable
data class PickupVerifyRequest(val tagUid: String)

/** POST .../arrive. 위치 권한이 없거나 위치를 못 얻으면 null 로 보내고 서버가 판단한다. */
@Serializable
data class ArriveRequest(val latitude: Double? = null, val longitude: Double? = null)

/** POST .../receipt/amount. 영수증에서 확인한 실제 금액. */
@Serializable
data class ReceiptAmountRequest(val orderItemId: Long, val amount: Int)

/** 영수증 대조 결과(A03, 서버 계산). 앱은 표시만 한다. */
@Serializable
data class ReceiptCheckDto(
    val lines: List<ReceiptLineDto>,
    val matchedCount: Int,
    /** 인식한 합계. */
    val recognizedTotal: Int,
    /** 주문 상품 합계(품절 제외). */
    val orderTotal: Int,
    /** 합계 등 일부가 안 보여서 사진이 더 필요하면 true(피그마 receiptMissingPartScreen). */
    val missingPart: Boolean = false,
    /** "플레인 베이글 12입 · 8,990원 자동 환불" 같은 품절 안내. */
    val soldOutText: String? = null,
)

@Serializable
data class ReceiptLineDto(
    val orderItemId: Long,
    val name: String,
    val recognizedAmount: Int,
    val orderAmount: Int,
    val matched: Boolean,
)
