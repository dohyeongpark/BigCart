package com.bigcart.core.fcm

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** FCM 데이터 메시지 type. TODO(명세 9장): 서버가 보내는 type 값과 맞춘다. */
enum class FcmType { ORDER_STATUS_CHANGED, ITEM_STATUS_CHANGED, NOTICE, UNKNOWN }

data class FcmEvent(
    val type: FcmType,
    val orderId: Long?,
    val title: String?,
    val body: String?,
)

/**
 * FCM 수신 → 화면 갱신 통로. 화면 갱신은 FCM 으로만 한다(폴링 없음).
 * 주문 상세 화면은 이 흐름을 구독하다가 자기 orderId 이벤트가 오면 재조회한다.
 */
object FcmEventBus {
    private val _events = MutableSharedFlow<FcmEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<FcmEvent> = _events.asSharedFlow()

    fun publish(event: FcmEvent) {
        _events.tryEmit(event)
    }
}
