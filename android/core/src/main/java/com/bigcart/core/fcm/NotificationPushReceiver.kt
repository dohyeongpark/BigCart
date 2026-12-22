package com.bigcart.core.fcm

import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.network.dto.Role
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/**
 * 지금 로그인한 회원 앞으로 온 푸시만 받아, 열린 화면에 알리고(재조회) 상단바 알림을 띄운다.
 * 제목이 없는 메시지는 재조회만 한다.
 */
class NotificationPushReceiver @Inject constructor(
    private val tokenStore: TokenStore,
    private val notifier: AccountNotifier,
) : PushReceiver {

    override fun receive(event: FcmEvent) {
        if (event.type == FcmType.UNKNOWN) return
        // 푸시로 막 깨어난 앱은 TokenStore 의 메모리 값이 아직 비어 있을 수 있어 저장된 세션을 읽는다(작업 스레드라 기다려도 된다).
        val session = runBlocking { tokenStore.currentSession() }
        if (session == null || !event.isFor(session)) return
        FcmEventBus.publish(event)
        val title = event.title ?: return
        // 쇼퍼의 새 주문 푸시는 서버가 알림함에 저장하지 않아 안 읽은 수에 들어가지 않는다. 쇼퍼 알림은 합치지 않고 주문마다 따로 띄운다.
        val unreadCount = event.unreadCount.takeIf { session.role == Role.CUSTOMER }
        notifier.show(title, event.body, event.orderId, unreadCount, roomId = event.roomId)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PushModule {
    @Binds abstract fun bindPushReceiver(impl: NotificationPushReceiver): PushReceiver
}
