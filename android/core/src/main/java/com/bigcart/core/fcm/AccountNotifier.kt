package com.bigcart.core.fcm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bigcart.core.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 알림을 눌러 앱을 열 때 바로 열 주문 번호(Long). app 의 MainActivity 가 읽어 로그인한 역할의 주문 화면으로 보낸다. */
const val EXTRA_OPEN_ORDER = "com.bigcart.extra.OPEN_ORDER"

/** 소분 구매 알림을 눌러 앱을 열 때 배달 과정을 열 방 번호(Long). */
const val EXTRA_OPEN_SPLIT_ROOM = "com.bigcart.extra.OPEN_SPLIT_ROOM"

/**
 * 상단바 알림을 띄우고 지운다. 계정이 바뀌는 순간 TokenStore 가 [clear] 를 불러 지금 계정의 알림만 남긴다.
 *
 * 앱 아이콘 숫자는 따로 정할 수 없고 상단바에 떠 있는 알림이 정한다. 알림이 여러 개면 홈 화면마다 세는 방식이 달라서,
 * 안 읽은 수를 아는 알림은 하나로 합쳐 띄우고 그 알림에 수를 넣는다.
 */
@Singleton
class AccountNotifier @Inject constructor(@ApplicationContext private val context: Context) {

    /**
     * @param unreadCount 앱 아이콘에 보일 안 읽은 알림 수. null 이면 합치지 않고 주문마다 따로 띄운다.
     * @param roomId 소분 구매 방 번호. 있으면 알림을 눌렀을 때 주문 상세 대신 그 방의 배달 과정을 연다.
     * @param silent 소리와 화면 위 팝업 없이 상단바에만 띄운다. 방금 온 알림이 아닐 때 쓴다.
     */
    fun show(title: String, body: String?, orderId: Long?, unreadCount: Int?, silent: Boolean = false, roomId: Long? = null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val manager = NotificationManagerCompat.from(context)
        // setSilent(true) 는 알림을 묶음(group)에 넣는다. 묶인 알림은 홈 화면이 수를 다르게 셀 수 있어 소리 없는 채널을 따로 쓴다.
        val channelId = if (silent) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_UNREAD, context.getString(R.string.fcm_channel_unread), NotificationManager.IMPORTANCE_LOW),
            )
            CHANNEL_UNREAD
        } else {
            ensureOrderChannel(context)
        }
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info) // TODO: 앱 아이콘으로 교체
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openApp(orderId, roomId))
            .setAutoCancel(true)
            .setNumber(unreadCount ?: 0)
            .build()
        when {
            unreadCount != null -> manager.notify(INBOX_ID, notification)
            // 방 번호와 주문 번호가 같아도 서로 덮어쓰지 않게 소분 구매는 태그로 나눈다.
            roomId != null -> manager.notify(TAG_SPLIT_ROOM, roomId.toInt(), notification)
            else -> manager.notify((orderId ?: 0L).toInt(), notification)
        }
    }

    /** 앱 배너를 눌러 확인한 알림을 상단바에서도 지운다. 번호는 [show] 와 같게 고른다. */
    fun cancel(orderId: Long?, unreadCount: Int?, roomId: Long?) {
        val manager = NotificationManagerCompat.from(context)
        when {
            unreadCount != null -> manager.cancel(INBOX_ID)
            roomId != null -> manager.cancel(TAG_SPLIT_ROOM, roomId.toInt())
            else -> manager.cancel((orderId ?: 0L).toInt())
        }
    }

    /** 상단바 알림을 모두 지운다. 앱 아이콘 숫자도 함께 사라진다. */
    fun clear() = NotificationManagerCompat.from(context).cancelAll()

    /** 알림을 누르면 앱을 열고, 소분 구매면 그 방의 배달 과정, 주문 알림이면 그 주문 화면까지 간다. */
    private fun openApp(orderId: Long?, roomId: Long?): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            ?: return null
        // extra 만 다른 PendingIntent 는 같은 것으로 취급되므로, 소분 구매는 음수 번호를 써서 주문과 겹치지 않게 한다.
        val requestCode = when {
            roomId != null -> { launch.putExtra(EXTRA_OPEN_SPLIT_ROOM, roomId); -roomId.toInt() }
            orderId != null -> { launch.putExtra(EXTRA_OPEN_ORDER, orderId); orderId.toInt() }
            else -> 0
        }
        return PendingIntent.getActivity(
            context, requestCode, launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private companion object {
        const val CHANNEL_UNREAD = "unread"
        const val TAG_SPLIT_ROOM = "splitRoom"

        /** 하나로 합친 알림의 id. 주문 번호와 쇼퍼 매장 도착 알림 id 는 양수라 겹치지 않는다. */
        const val INBOX_ID = -1
    }
}
