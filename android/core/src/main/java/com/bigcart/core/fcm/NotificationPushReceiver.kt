package com.bigcart.core.fcm

import android.content.Context
import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.network.dto.Role
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/**
 * 지금 로그인한 회원 앞으로 온 푸시만 받아, 열린 화면에 알리고(재조회) 알림을 보여 준다.
 * 앱을 보고 있으면 화면 위쪽 배너, 앱이 꺼져 있거나 뒤에 있으면 시스템 팝업이다. 어느 쪽인지는 broadcast 를 받은 화면이 있는지로 정한다.
 * 제목이 없는 메시지는 재조회만 한다.
 */
class NotificationPushReceiver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tokenStore: TokenStore,
    private val notifier: AccountNotifier,
) : PushReceiver {

    override fun receive(event: FcmEvent) {
        if (event.type == FcmType.UNKNOWN) return
        // 푸시로 막 깨어난 앱은 TokenStore 의 메모리 값이 아직 비어 있을 수 있어 저장된 세션을 읽는다(작업 스레드라 기다려도 된다).
        val session = runBlocking { tokenStore.currentSession() }
        if (session == null || !event.isFor(session)) return
        FcmEventBus.publish(event)
        if (event.type == FcmType.SPLIT_ROOM_CHANGED) return // 내가 있는 방이 바뀌었다는 신호다. 알림은 띄우지 않고 열린 화면만 다시 받는다.
        val title = event.title ?: return
        // 쇼퍼의 새 주문 푸시는 서버가 알림함에 저장하지 않아 안 읽은 수에 들어가지 않는다. 쇼퍼 알림은 합치지 않고 주문마다 따로 띄운다.
        val unreadCount = event.unreadCount.takeIf { session.role == Role.CUSTOMER }
        val banner = PushBannerData(title, event.body, event.orderId, event.roomId, unreadCount)
        sendPushBroadcast(context, banner) { shownInApp ->
            // 앱 배너로 이미 보여 줬으면 시스템 팝업은 띄우지 않고, 앱 아이콘 숫자와 상단바 기록만 소리 없이 남긴다.
            notifier.show(title, event.body, event.orderId, unreadCount, silent = shownInApp, roomId = event.roomId)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PushModule {
    @Binds abstract fun bindPushReceiver(impl: NotificationPushReceiver): PushReceiver
}
