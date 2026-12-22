package com.bigcart.core.fcm

import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.apiCall
import com.bigcart.core.network.dto.FcmTokenRequest
import com.bigcart.core.network.dto.Role
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/** FCM 수신 서비스. 지금 로그인한 회원 앞으로 온 푸시만 받아 data["type"] 으로 분기한다. */
@AndroidEntryPoint
class BigCartMessagingService : FirebaseMessagingService() {

    @Inject lateinit var tokenStore: TokenStore
    @Inject lateinit var memberApi: MemberApi
    @Inject lateinit var notifier: AccountNotifier

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        scope.launch {
            tokenStore.saveFcmToken(token)
            // 로그인 상태일 때만 서버에 등록. 로그인 직후에도 한 번 더 등록한다.
            if (tokenStore.currentSession() != null) {
                apiCall { memberApi.updateFcmToken(FcmTokenRequest(token)) }
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val type = runCatching { FcmType.valueOf(data["type"].orEmpty()) }.getOrDefault(FcmType.UNKNOWN)
        val event = FcmEvent(
            type = type,
            orderId = data["orderId"]?.toLongOrNull(),
            title = data["title"] ?: message.notification?.title,
            body = data["body"] ?: message.notification?.body,
            userId = data["userId"]?.toLongOrNull(),
            unreadCount = data["unreadCount"]?.toIntOrNull(),
        )
        // 푸시로 막 깨어난 앱은 TokenStore 의 메모리 값이 아직 비어 있을 수 있어 저장된 세션을 읽는다(작업 스레드라 기다려도 된다).
        val session = runBlocking { tokenStore.currentSession() }
        if (session == null || !event.isFor(session)) return
        when (type) {
            FcmType.ORDER_STATUS_CHANGED, FcmType.ITEM_STATUS_CHANGED -> {
                FcmEventBus.publish(event) // 열려 있는 주문 상세가 재조회
                showNotification(event, session.role)
            }
            FcmType.NOTICE -> {
                FcmEventBus.publish(event) // 회원권 심사 결과: 쇼퍼 인증 화면이 재조회
                showNotification(event, session.role)
            }
            FcmType.UNKNOWN -> Unit
        }
    }

    private fun showNotification(event: FcmEvent, role: Role) {
        val title = event.title ?: return // 제목이 없으면 화면만 새로 고치는 푸시다
        // 쇼퍼 앱에는 알림함이 없어 읽음 처리를 못 하니, 안 읽은 수를 쓰면 숫자가 줄지 않는다.
        val unreadCount = event.unreadCount.takeIf { role == Role.CUSTOMER }
        notifier.show(title, event.body, event.orderId, unreadCount)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
