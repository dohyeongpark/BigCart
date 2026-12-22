package com.bigcart.core.fcm

import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.apiCall
import com.bigcart.core.network.dto.FcmTokenRequest
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** FCM 수신 서비스. 받은 메시지는 [PushReceiver] 가 처리한다. */
@AndroidEntryPoint
class BigCartMessagingService : FirebaseMessagingService() {

    @Inject lateinit var tokenStore: TokenStore
    @Inject lateinit var memberApi: MemberApi
    @Inject lateinit var push: PushReceiver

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

    override fun onMessageReceived(message: RemoteMessage) =
        push.receive(fcmEventOf(message.data, message.notification?.title, message.notification?.body))

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
