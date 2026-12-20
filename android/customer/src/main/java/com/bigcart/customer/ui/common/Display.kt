package com.bigcart.customer.ui.common

import com.bigcart.core.designsystem.BadgeState
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import java.text.NumberFormat
import java.util.Locale

/** "누적 1,204개 주문" */
fun orderCountText(count: Int): String? =
    if (count <= 0) null else "누적 ${NumberFormat.getNumberInstance(Locale.KOREA).format(count)}개 주문"

/** 서버 품목 상태 → 배지. PENDING 은 장보는 중이면 "찾는 중", 아니면 "대기"로 보여 준다(표시만). */
fun ItemStatus.badge(orderStatus: OrderStatus): BadgeState? = when (this) {
    ItemStatus.PICKED -> BadgeState.Packed
    ItemStatus.SOLD_OUT -> BadgeState.OutOfStock
    ItemStatus.PENDING -> when (orderStatus) {
        OrderStatus.SHOPPING -> BadgeState.Searching
        // 취소된 주문의 품목은 더 진행되지 않으니 "대기"를 붙이지 않는다(실기기 확인 2026-12-18).
        OrderStatus.CANCELED -> null
        else -> BadgeState.Waiting
    }
}

/** 기획서 주문 상세 헤더 문구. */
fun OrderStatus.headline(): String = when (this) {
    OrderStatus.PLACED -> "주문이 접수됐어요"
    OrderStatus.ASSIGNED -> "쇼퍼가 배정됐어요"
    OrderStatus.SHOPPING -> "장보는 중이에요"
    OrderStatus.PAID -> "결제가 완료됐어요"
    OrderStatus.DELIVERING -> "배송을 시작했어요"
    OrderStatus.COMPLETED -> "수령이 완료됐어요"
    OrderStatus.CANCELED -> "주문이 취소됐어요"
}

/** 6단계 진행 바 라벨(피그마 OrderStepper). */
val stepperLabels = listOf("접수", "쇼퍼 배정", "장보는 중", "결제 완료", "배송 중", "수령 완료")

