package com.bigcart.core.network.dto

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import kotlinx.serialization.Serializable

/*
 * 쇼퍼 앱 DTO. 상태(status)·금액은 전부 서버 값이며 앱은 표시만 한다.
 * 동작 API(수락·담음·품절·영수증·배송)의 요청·응답도 여기 둔다.
 * 필드는 서버 shopper/dto 의 같은 이름 record 와 맞췄다(2026-12-15). 서버의 receiveType·locker 필드는 픽업 제거로 받지 않는다.
 */

/** GET /api/shopper/orders/available, GET /api/shopper/orders 의 목록 항목. */
@Serializable
data class ShopperOrderSummaryDto(
    val id: Long,
    val storeName: String,
    val status: OrderStatus,
    /** 원본 이름. 화면에서는 NameMasker 로 가려서 보여 준다. */
    val customerName: String,
    val itemCount: Int,
    val createdAt: String,
    /** 배송지 동네(예: "대구 수성구"). */
    val destination: String? = null,
)

/** GET /api/shopper/orders/{orderId} 및 쇼퍼 동작 API 들의 응답(바뀐 주문 전체). */
@Serializable
data class ShopperOrderDetailDto(
    val id: Long,
    val storeName: String,
    val status: OrderStatus,
    val customerName: String,
    val customerPhone: String? = null,
    val address: String? = null,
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
    /** 올린 영수증 증빙 이미지 경로. 안 올렸으면 null. */
    val receiptImageUrl: String? = null,
    /** 기기가 대조해 올린 일치 품목 수(서버는 기록만). */
    val receiptMatchCount: Int? = null,
    /** 기기가 인식해 올린 영수증 합계(서버는 기록만). */
    val receiptTotal: Int? = null,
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

/** POST .../arrive. 위치 권한이 없거나 위치를 못 얻으면 null 로 보내고 서버가 판단한다. */
@Serializable
data class ArriveRequest(val latitude: Double? = null, val longitude: Double? = null)

// 영수증 대조(A03)는 기기가 한다(서버 SCRUM-36). 대조 결과 모델은 shopper 모듈 receipt 패키지에 있다.

/**
 * GET /api/shoppers/membership 응답(서버 MembershipStatusDto). 아직 인증하지 않았으면 값이 모두 null.
 * status: PENDING / APPROVED / REJECTED. [validUntil] 은 인증 만료일(yyyy-MM-dd).
 * TODO(B-서버): 서버 MembershipStatusDto 에 validUntil(인증일 + 1년) 추가. 없으면 앱은 만료일을 표시하지 않는다.
 */
@Serializable
data class MembershipStatusDto(
    val status: String? = null,
    val rejectReason: String? = null,
    val submittedAt: String? = null,
    val reviewedAt: String? = null,
    val validUntil: String? = null,
)

/**
 * 회원권 기기 인증 결과. 앞면(카드 종류)·뒷면(회원번호 형식·이름 일치)을 기기에서 확인한 뒤 결과만 보낸다.
 * 사진·회원번호·이름은 보내지 않는다(회원권 정보 미저장).
 * [cardType] GOLD_STAR / BUSINESS / EXECUTIVE.
 */
@Serializable
data class MembershipVerifyRequest(
    val cardType: String,
    val frontChecked: Boolean = true,
    val backChecked: Boolean = true,
    val nameMatched: Boolean = true,
)
