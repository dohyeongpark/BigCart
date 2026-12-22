package com.bigcart.core.fcm

import com.bigcart.core.datastore.Session
import com.bigcart.core.util.memberIdOf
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
    /** 받는 회원 번호. 이 값을 보내지 않는 예전 서버면 null. */
    val userId: Long? = null,
    /** 받는 회원의 안 읽은 알림 수(이 알림 포함). 알림함에 저장하지 않는 푸시면 null. */
    val unreadCount: Int? = null,
    /** 소분 구매 방 번호. 있으면 소분 구매 주문의 알림이고, 누르면 그 방의 배달 과정 화면을 연다. */
    val roomId: Long? = null,
) {
    /**
     * 지금 로그인한 회원 앞으로 온 푸시인지. 로그아웃이나 토큰 등록이 서버에 닿지 못하면
     * 서버는 이 폰을 앞 계정의 것으로 알고 앞 계정의 푸시를 계속 보낸다.
     */
    fun isFor(session: Session): Boolean = userId == null || userId == memberIdOf(session.accessToken)
}

/**
 * FCM data → 이벤트. 소분 구매도 일반 주문과 같은 type 을 쓰고 roomId 만 더 온다. 모르는 type 은 UNKNOWN.
 * 지금 서버는 roomId 를 보내지 않는다. 그때는 주문 상세가 splitRoom 을 보고 소분 구매 화면을 그린다. TODO(B-서버): roomId 추가.
 */
fun fcmEventOf(data: Map<String, String>, fallbackTitle: String? = null, fallbackBody: String? = null) = FcmEvent(
    type = FcmType.entries.firstOrNull { it.name == data["type"] } ?: FcmType.UNKNOWN,
    orderId = data["orderId"]?.toLongOrNull(),
    title = data["title"] ?: fallbackTitle,
    body = data["body"] ?: fallbackBody,
    userId = data["userId"]?.toLongOrNull(),
    unreadCount = data["unreadCount"]?.toIntOrNull(),
    roomId = data["roomId"]?.toLongOrNull(),
)

/** 받은 푸시를 처리하는 곳(열린 화면 재조회 + 알림 표시). 실제 FCM 과 가짜 저장소의 서버 흉내가 같은 길을 쓴다. */
fun interface PushReceiver {
    fun receive(event: FcmEvent)
}

/**
 * FCM 수신 → 화면 갱신 통로. 고객 주문 상세는 FCM 이 늦거나 빠질 때를 대비해 화면이 보이는 동안 10초 폴링도 한다(SCRUM-95).
 * 주문 상세 화면은 자기 orderId 이벤트가 오면, 목록·알림함·쇼퍼 인증 화면은 어떤 이벤트든 오면 재조회한다.
 */
object FcmEventBus {
    private val _events = MutableSharedFlow<FcmEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<FcmEvent> = _events.asSharedFlow()

    fun publish(event: FcmEvent) {
        _events.tryEmit(event)
    }
}
