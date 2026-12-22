package com.bigcart.customer.navigation

import kotlinx.serialization.Serializable

/**
 * 소분 구매·소액 구매에서 NavHost 에 쌓는 화면(하단 탭 밖). core 의 Route 를 건드리지 않으려고 customer 안에 둔다.
 * 방 목록·방 만들기·방 상세·수량 선택은 하단 탭("소분 구매") 안에서 바뀌는 화면이라 여기 없다(GroupBuyTab 의 내부 단계).
 */
sealed interface GroupBuyRoute {
    /** 장바구니를 "소액 구매" 탭으로 연다(수량 선택의 "소액 구매에 담기" 뒤). */
    @Serializable data object SmallCart : GroupBuyRoute
    /** 소액 구매 주문서(배송 시간 선택 → 결제). */
    @Serializable data object SmallCheckout : GroupBuyRoute
    /** 접수된 소분 구매의 배달 과정(내 몫의 주문). 방 상세의 [배달 과정 보기]와 알림에서 연다. */
    @Serializable data class SplitOrder(val roomId: Long) : GroupBuyRoute
}

/** CustomerHome 백스택 항목의 savedStateHandle 키: 소분 구매 탭에서 바로 열 방(수량 선택). 장바구니 "수량 변경" 용. */
internal const val REQUESTED_SPLIT_ROOM = "requestedSplitRoom"

/** CustomerHome 백스택 항목의 savedStateHandle 키: 소액 주문서에서 막 결제한 방(참여 완료 화면). */
internal const val JOINED_SPLIT_ROOM = "joinedSplitRoom"
