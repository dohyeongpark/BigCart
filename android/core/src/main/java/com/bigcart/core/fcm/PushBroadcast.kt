package com.bigcart.core.fcm

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat

/** 푸시가 왔다고 앱 안에만 알리는 broadcast. 앱 화면이 떠 있으면 [PushBannerReceiver] 가 받는다. */
private const val ACTION_PUSH = "com.bigcart.action.PUSH"

private const val EXTRA_TITLE = "title"
private const val EXTRA_BODY = "body"
private const val EXTRA_ORDER = "orderId"
private const val EXTRA_ROOM = "roomId"
private const val EXTRA_UNREAD = "unreadCount"

/** 앱 화면 위쪽 배너에 보일 푸시. */
data class PushBannerData(
    val title: String,
    val body: String?,
    val orderId: Long?,
    val roomId: Long?,
    val unreadCount: Int?,
)

/**
 * 푸시를 순서 있는 broadcast 로 보내고, 화면이 배너로 보여 줬는지를 [onResult] 로 알려 준다.
 * 앱이 꺼져 있거나 뒤에 있으면 받는 화면이 없어 false 가 온다.
 */
internal fun sendPushBroadcast(context: Context, data: PushBannerData, onResult: (shownInApp: Boolean) -> Unit) {
    val intent = Intent(ACTION_PUSH)
        .setPackage(context.packageName) // 다른 앱은 주문 알림 내용을 받지 못하게
        .addFlags(Intent.FLAG_RECEIVER_FOREGROUND) // 바로 전달되게
        .putExtra(EXTRA_TITLE, data.title)
        .putExtra(EXTRA_BODY, data.body)
    data.orderId?.let { intent.putExtra(EXTRA_ORDER, it) }
    data.roomId?.let { intent.putExtra(EXTRA_ROOM, it) }
    data.unreadCount?.let { intent.putExtra(EXTRA_UNREAD, it) }
    val last = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onResult(resultCode == Activity.RESULT_OK)
    }
    context.sendOrderedBroadcast(intent, null, last, null, Activity.RESULT_CANCELED, null, null)
}

/** 화면이 보이는 동안(onStart~onStop)만 등록해 푸시를 배너로 보여 준다. */
class PushBannerReceiver(private val onPush: (PushBannerData) -> Unit) : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: return
        onPush(
            PushBannerData(
                title = title,
                body = intent.getStringExtra(EXTRA_BODY),
                orderId = intent.longOrNull(EXTRA_ORDER),
                roomId = intent.longOrNull(EXTRA_ROOM),
                unreadCount = if (intent.hasExtra(EXTRA_UNREAD)) intent.getIntExtra(EXTRA_UNREAD, 0) else null,
            ),
        )
        resultCode = Activity.RESULT_OK // 시스템 팝업을 또 띄우지 않게 알린다
    }

    fun register(context: Context) {
        ContextCompat.registerReceiver(context, this, IntentFilter(ACTION_PUSH), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun Intent.longOrNull(key: String) = if (hasExtra(key)) getLongExtra(key, 0L) else null
}
