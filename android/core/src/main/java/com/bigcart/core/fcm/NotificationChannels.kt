package com.bigcart.core.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.bigcart.core.R

/** 예전 주문 알림 채널(중요도 DEFAULT). 상단바에만 쌓이고 화면 위로 뜨지 않았다. */
private const val CHANNEL_ORDER_OLD = "order"

/** 화면 맨 위 팝업(헤드업)으로 뜨는 주문 알림 채널. */
private const val CHANNEL_ORDER_POPUP = "order_popup"

/**
 * 고객·쇼퍼의 주문 알림과 매장 도착 알림이 함께 쓰는 채널을 만들고 id 를 돌려준다.
 *
 * 중요도가 HIGH 여야 앱을 보고 있을 때도, 다른 앱을 쓸 때도 화면 맨 위에 팝업으로 뜬다.
 * 이미 만든 채널의 중요도는 앱이 올릴 수 없어서 새 id 로 만들고, 예전 채널은 폰 설정에 두 개가 보이지 않게 지운다.
 */
fun ensureOrderChannel(context: Context): String {
    val manager = NotificationManagerCompat.from(context)
    manager.createNotificationChannel(
        NotificationChannel(CHANNEL_ORDER_POPUP, context.getString(R.string.fcm_channel_order), NotificationManager.IMPORTANCE_HIGH),
    )
    manager.deleteNotificationChannel(CHANNEL_ORDER_OLD)
    return CHANNEL_ORDER_POPUP
}
