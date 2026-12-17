package com.bigcart.shopper.device

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/**
 * 디버그 빌드 전용: 실제 매장에 가지 않고 지오펜스 → 알림 흐름을 기기에서 확인한다.
 * 지금 위치에 지오펜스를 걸면(INITIAL_TRIGGER_ENTER) 곧바로 진입으로 판정돼 도착 알림이 뜬다.
 *
 *   adb shell am broadcast -n com.bigcart.app/com.bigcart.shopper.device.GeofenceDebugReceiver --el orderId 1026
 *
 * 위치 "항상 허용"이 없으면 등록하지 않고 로그(StoreGeofence)만 남긴다.
 */
class GeofenceDebugReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val orderId = intent.getLongExtra("orderId", 1026L)
        if (!StoreGeofence.canRegister(context)) {
            Log.i(TAG, "debug: 위치 항상 허용이 없어 등록 안 함")
            return
        }
        val pending = goAsync()
        LocationServices.getFusedLocationProviderClient(context)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { loc ->
                if (loc == null) {
                    Log.w(TAG, "debug: 현재 위치를 못 받음")
                } else {
                    val ok = StoreGeofence.registerAt(context, orderId, "테스트 매장(현재 위치)", loc.latitude, loc.longitude, 200f)
                    Log.i(TAG, "debug: 현재 위치에 지오펜스 등록 요청 ok=$ok acc=${loc.accuracy}m")
                }
                pending.finish()
            }
            .addOnFailureListener { Log.w(TAG, "debug: 위치 실패", it); pending.finish() }
    }

    private companion object {
        const val TAG = "StoreGeofence"
    }
}
