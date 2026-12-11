package com.bigcart.core.model

import kotlinx.serialization.Serializable

/**
 * 서버 주문 상태. 앱은 이 값을 "표시"만 하고 전이(다음 상태 결정)는 하지 않는다.
 * step 은 6단계 진행 바의 위치(0~5)로, 화면 표시용 매핑이다.
 */
@Serializable
enum class OrderStatus(val label: String, val step: Int) {
    PLACED("주문 접수", 0),
    ASSIGNED("쇼퍼 배정", 1),
    SHOPPING("장보는 중", 2),
    PAID("결제 완료", 3),
    DELIVERING("배달 중", 4),
    COMPLETED("완료", 5),
    CANCELED("취소됨", -1);

    companion object {
        /** 진행 바에 그릴 6단계 (취소 제외). */
        val progressSteps: List<OrderStatus> = entries.filter { it.step >= 0 }.sortedBy { it.step }
    }
}

@Serializable
enum class ItemStatus(val label: String) {
    PENDING("담기 전"),
    PICKED("담음"),
    SOLD_OUT("품절 (차액 환불)"),
}

@Serializable
enum class ReceiveType(val label: String) {
    DELIVERY("배달"),
    PICKUP("픽업존 보관함"),
}
