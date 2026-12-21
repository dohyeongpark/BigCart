package com.bigcart.core.fcm

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * FCM 데이터 메시지 type. 서버 NotificationType.fcmType 과 같다(2026-12-14 대조):
 * 상태 변경·자동 취소·매장 도착 → ORDER_STATUS_CHANGED, 담음·품절 → ITEM_STATUS_CHANGED, 회원권 결과 → NOTICE.
 */
enum class FcmType { ORDER_STATUS_CHANGED, ITEM_STATUS_CHANGED, NOTICE, UNKNOWN }

data class FcmEvent(
    val type: FcmType,
    val orderId: Long?,
    val title: String?,
    val body: String?,
)

/**
 * FCM 수신 → 화면 갱신 통로. 화면 갱신은 FCM 으로만 한다(폴링 없음).
 * 주문 상세 화면은 자기 orderId 이벤트가 오면, 목록·알림함·쇼퍼 인증 화면은 어떤 이벤트든 오면 재조회한다.
 */
object FcmEventBus {
    private val _events = MutableSharedFlow<FcmEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<FcmEvent> = _events.asSharedFlow()

    fun publish(event: FcmEvent) {
        _events.tryEmit(event)
    }
}
