package com.bigcart.core.network.dto

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import kotlinx.serialization.Serializable

/*
 * 쇼퍼 앱 DTO. 상태(status)·금액은 전부 서버 값이며 앱은 표시만 한다.
 * 동작 API(수락·담음·품절·영수증 요약·배송)의 요청·응답도 여기 둔다.
 * 필드는 서버 shopper/dto 의 같은 이름 record 와 맞췄다(2026-12-15). 서버의 receiveType·locker 필드는 픽업 제거로 받지 않는다.
 */

/** GET /api/shopper/orders/available, GET /api/shopper/orders 의 목록 항목. */
@Serializable
data class ShopperOrderSummaryDto(
    val id: Long,
    val storeName: String,
    val status: OrderStatus,
    /** 서버가 정한 고객 표시 이름(닉네임, 없으면 이미 가린 실명 "김○○", SCRUM-77). 앱에서 다시 가리지 않는다. */
    val customerName: String,
    val itemCount: Int,
    val createdAt: String,
    /** 배송지 동네(예: "대구 수성구"). */
    val destination: String? = null,
    /** 배송 날짜(yyyy-MM-dd). 고르지 않은 일반 주문은 null. */
    val deliveryDate: String? = null,
    /** 고객이 고른 희망 배송 시간(HH:mm). 소분 주문은 날짜만 있고 null. 시간대(slotId)를 주던 이전 서버의 응답에서도 null. */
    val deliveryTime: String? = null,
    /** 소분 주문이면 그 방(같은 방의 주문마다 한 줄씩 오고 이 값은 모두 같다), 일반 주문은 null. */
    val splitRoom: ShopperSplitRoomDto? = null,
)

/** 소분 주문이 속한 방. 쇼퍼는 [products] 를 한 묶음씩 사서 [orders] 의 수량대로 나누고 그 순서대로 배달한다. */
@Serializable
data class ShopperSplitRoomDto(
    val roomId: Long,
    val title: String,
    /** 방 전체의 주문 상태(모집 상태가 아니다). 모든 배송지를 마쳐야 COMPLETED. */
    val status: OrderStatus,
    /** 살 묶음 상품(방장이 고른 순서). 품절된 상품은 빠진다. */
    val products: List<ShopperSplitRoomProductDto>,
    /** 매장에서 가까운 순. */
    val orders: List<ShopperSplitRoomOrderDto>,
)

/** 방이 나누는 묶음 상품. [productName] 에는 규격까지 들어 있다. */
@Serializable
data class ShopperSplitRoomProductDto(val productId: Long, val productName: String, val bundlePrice: Int, val bundleCount: Int)

/** 한 사람에게 나눠 줄 상품과 낱개 수. */
@Serializable
data class ShopperSplitRoomItemDto(val productId: Long, val productName: String, val quantity: Int)

/**
 * 소분 방의 주문 한 건이자 배송지 한 곳.
 * 수락 전과 이 주문의 배달 완료·취소 뒤에는 [address] 가 동네까지만 오고 [distanceFromStoreM] 는 null 이다(순서는 그대로 가까운 순).
 */
@Serializable
data class ShopperSplitRoomOrderDto(
    val orderId: Long,
    val customerName: String,
    /** 품절된 상품은 빠진다. */
    val items: List<ShopperSplitRoomItemDto>,
    val address: String,
    val distanceFromStoreM: Int? = null,
    val status: OrderStatus,
)

/** GET /api/shopper/orders/{orderId} 및 쇼퍼 동작 API 들의 응답(바뀐 주문 전체). */
@Serializable
data class ShopperOrderDetailDto(
    val id: Long,
    val storeName: String,
    val status: OrderStatus,
    val customerName: String,
    /** 고객 전화번호. 쇼퍼가 맡아 일하는 동안(배정~배송 중)에만 오고 수락 전·배달 완료·취소면 null. */
    val customerPhone: String? = null,
    /** 배송지 주소. 전화번호가 오지 않을 때는 동네(동이나 길 이름)까지만 온다. */
    val address: String? = null,
    /** 고객 요청 사항. 전화번호가 오지 않을 때는 null. */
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
    /** 기기가 대조해 올린 일치 품목 수(서버는 기록만). */
    val receiptMatchCount: Int? = null,
    /** 기기가 인식해 올린 영수증 합계(서버는 기록만). */
    val receiptTotal: Int? = null,
    /** 배송 날짜(yyyy-MM-dd). 고르지 않은 일반 주문은 null. */
    val deliveryDate: String? = null,
    /** 고객이 고른 희망 배송 시간(HH:mm). 소분 주문은 날짜만 있고 null. 시간대(slotId)를 주던 이전 서버의 응답에서도 null. */
    val deliveryTime: String? = null,
    /** 소분 주문이면 그 방, 일반 주문은 null. */
    val splitRoom: ShopperSplitRoomDto? = null,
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
    /** 상품 사진 주소(서버 product.image). 없으면 null 이고 화면은 아이콘을 그린다. */
    val imageUrl: String? = null,
    /** 기기가 영수증에서 읽어 올린 이 품목 줄의 금액(참고용, 서버는 기록만). 못 읽었거나 안 올렸으면 null. */
    val receiptPrice: Int? = null,
)

/** 정산 기간(한국 날짜). 하루 = 오늘, 1주일 = 이번 주 월~일, 한 달 = 이번 달 1일~말일. */
@Serializable
enum class SettlementPeriod { DAY, WEEK, MONTH }

/**
 * GET /api/shopper/settlements?period= 응답(서버 ShopperSettlementController, SCRUM-122).
 * 쇼퍼는 상품값·대행 수수료를 뺀 배달비만 받고, 완료한 배달 한 건마다 같은 금액이다. 소분 구매는 배송지 한 곳이 한 건이다.
 * 기간·금액·건수·묶음은 모두 서버 값이고 앱은 표시만 한다.
 */
@Serializable
data class ShopperSettlementDto(
    val period: SettlementPeriod,
    /** yyyy-MM-dd. */
    val startDate: String,
    /** yyyy-MM-dd(이 날까지 포함). */
    val endDate: String,
    val deliveryCount: Int,
    val totalAmount: Int,
    /** 하루일 때 주문별 내역. 최근에 완료한 배달부터. */
    val deliveries: List<ShopperSettlementDeliveryDto> = emptyList(),
    /** 1주일은 날짜별, 한 달은 주별 내역. 최근부터, 배달이 있는 것만. */
    val groups: List<ShopperSettlementGroupDto> = emptyList(),
)

@Serializable
data class ShopperSettlementDeliveryDto(val orderId: Long, val storeName: String, val completedAt: String, val amount: Int)

@Serializable
data class ShopperSettlementGroupDto(val startDate: String, val endDate: String, val deliveryCount: Int, val amount: Int)

/** POST .../arrive. 위치 권한이 없거나 위치를 못 얻으면 null 로 보내고 서버가 판단한다. */
@Serializable
data class ArriveRequest(val latitude: Double? = null, val longitude: Double? = null)

/** POST api/shopper/location. 배송 중인 쇼퍼의 지금 위치. 위치를 못 얻었으면 둘 다 null 로 보낸다(본문은 빈 객체가 된다). */
@Serializable
data class ShopperLocationRequest(val latitude: Double? = null, val longitude: Double? = null)

/** [delivering] 이 false 면 배송 중인 주문이 없으니 위치 보내기를 멈춘다. */
@Serializable
data class ShopperLocationResponse(val delivering: Boolean)

/**
 * POST .../receipt. 기기가 대조한 영수증 요약(A03, 서버 SCRUM-36). 사진은 보내지 않는다.
 * 서버는 대조·금액 검증 없이 기록만 하고, 다시 보내면 통째로 덮어쓴다. 금액은 참고용이라 결제·환불 계산에 쓰지 않는다.
 * 대조 결과 모델은 shopper 모듈 receipt 패키지에 있다.
 */
@Serializable
data class ReceiptSummaryRequest(
    /** 기기가 주문과 일치로 본 품목 수. */
    val matchedCount: Int,
    /** 영수증 합계 줄의 금액. 합계 줄을 못 읽었으면 null 이고 보내지 않는다. */
    val recognizedTotal: Int? = null,
    /** orderItemId → 영수증에 찍힌 그 품목 줄의 금액(단가 × 수량, 할인 줄 제외). 못 읽은 품목은 넣지 않는다. */
    val itemPrices: Map<Long, Int> = emptyMap(),
)

/**
 * GET /api/shoppers/membership 응답(서버 MembershipStatusDto). 아직 인증하지 않았으면 status 가 null.
 * status: PENDING(관리자 심사 중) / APPROVED(쇼퍼 활동 가능) / REJECTED(반려, 다시 제출) / EXPIRED(유효 기간 지남, 다시 제출)
 * / REVOKED(관리자가 승인을 취소했고 효력이 생김, 다시 제출). 유효한 승인이 있으면 갱신 심사 중이어도 APPROVED 다.
 * 승인 여부는 이 서버 값만 따른다.
 * [validUntil] 은 인증 만료일(yyyy-MM-dd, 서버 LocalDate). 승인 전이면 null. 앱은 표시만 하고 이 값으로 만료를 판단하지 않는다.
 * [canSubmit] 은 지금 새 사진을 낼 수 있는지다(반려·만료·취소 뒤, 만료가 가까운 승인, 취소 예정인 승인). 앱이 날짜로 따지지 않는다.
 * [renewableFrom] 은 갱신 사진을 낼 수 있게 되는 날(yyyy-MM-dd). APPROVED 가 아니면 null.
 */
@Serializable
data class MembershipStatusDto(
    val status: String? = null,
    val rejectReason: String? = null,
    val submittedAt: String? = null,
    val reviewedAt: String? = null,
    val validUntil: String? = null,
    val canSubmit: Boolean = false,
    val renewableFrom: String? = null,
    /** 승인이 유효한 동안 낸 갱신 제출. 없으면 null. */
    val renewal: MembershipRenewalDto? = null,
    /** 승인 취소. 예정이면 status 는 APPROVED, 효력이 생겼으면 REVOKED. 없으면 null. */
    val revocation: MembershipRevocationDto? = null,
)

/** 갱신 제출의 심사 상태. status 는 PENDING 또는 REJECTED. */
@Serializable
data class MembershipRenewalDto(
    val status: String? = null,
    val rejectReason: String? = null,
    val submittedAt: String? = null,
    val reviewedAt: String? = null,
)

/** 승인 취소. [effectiveOn](yyyy-MM-dd)부터 새 주문을 받을 수 없다. */
@Serializable
data class MembershipRevocationDto(
    val reason: String? = null,
    val effectiveOn: String? = null,
    val revokedAt: String? = null,
)

