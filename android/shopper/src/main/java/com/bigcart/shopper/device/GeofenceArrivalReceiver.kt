package com.bigcart.shopper.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent

/**
 * 매장 지오펜스 진입(앱이 꺼져 있어도 Play services 가 깨운다) → "매장에 도착했어요" 알림.
 * 장보기 시작(arrive API)은 부르지 않는다. 쇼퍼가 알림을 눌러 주문 화면에서 [장보기 시작]을 누르면 서버가 좌표를 다시 검증한다.
 */
class GeofenceArrivalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            Log.w(TAG, "지오펜스 오류 code=${event.errorCode}")
            return
        }
        if (event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        event.triggeringGeofences.orEmpty().forEach { fence ->
            val (orderId, storeName) = GeofenceIds.decode(fence.requestId) ?: return@forEach
            Log.i(TAG, "매장 도착 order=$orderId store=$storeName")
            notifyArrival(context, orderId, storeName)
            // 한 번 알렸으면 더 울리지 않게 지운다. 다시 나갔다 들어와도 주문 화면에서 확인할 수 있다.
            StoreGeofence.remove(context, orderId)
        }
    }

    companion object {
        const val ACTION = "com.bigcart.shopper.action.STORE_GEOFENCE"
        private const val TAG = "StoreGeofence"
    }
}
