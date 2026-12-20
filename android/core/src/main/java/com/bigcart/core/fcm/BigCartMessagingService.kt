package com.bigcart.core.fcm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bigcart.core.R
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

/** 알림을 눌러 앱을 열 때 바로 열 주문 번호(Long). app 의 MainActivity 가 읽어 로그인한 역할의 주문 화면으로 보낸다. */
const val EXTRA_OPEN_ORDER = "com.bigcart.extra.OPEN_ORDER"

/** FCM 수신 서비스. data["type"] 으로 분기한다. */
@AndroidEntryPoint
class BigCartMessagingService : FirebaseMessagingService() {

    @Inject lateinit var tokenStore: TokenStore
    @Inject lateinit var memberApi: MemberApi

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
        )
        when (type) {
            FcmType.ORDER_STATUS_CHANGED, FcmType.ITEM_STATUS_CHANGED -> {
                FcmEventBus.publish(event) // 열려 있는 주문 상세가 재조회
                showNotification(event)
            }
            FcmType.NOTICE -> {
                FcmEventBus.publish(event) // 회원권 심사 결과: 쇼퍼 인증 화면이 재조회
                showNotification(event)
            }
            FcmType.UNKNOWN -> Unit
        }
    }

    private fun showNotification(event: FcmEvent) {
        if (event.title == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ORDER, getString(R.string.fcm_channel_order), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ORDER)
            .setSmallIcon(android.R.drawable.ic_dialog_info) // TODO: 앱 아이콘으로 교체
            .setContentTitle(event.title)
            .setContentText(event.body)
            .setContentIntent(openApp(event.orderId))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(this).notify((event.orderId ?: 0L).toInt(), notification)
    }

    /** 알림을 누르면 앱을 열고, 주문 알림이면 그 주문 화면까지 간다. */
    private fun openApp(orderId: Long?): PendingIntent? {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            ?: return null
        if (orderId != null) launch.putExtra(EXTRA_OPEN_ORDER, orderId)
        return PendingIntent.getActivity(
            this, (orderId ?: 0L).toInt(), launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ORDER = "order"
    }
}
