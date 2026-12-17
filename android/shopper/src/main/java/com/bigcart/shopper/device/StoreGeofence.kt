package com.bigcart.shopper.device

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

/*
 * S02 매장 도착 지오펜스: 앱이 꺼져 있어도 GPS(Play services 위치)로 매장 반경 진입을 감지해 알림을 띄운다.
 * - 주문을 수락해 매장 이동(ASSIGNED) 상태가 되면 그 주문의 매장 둘레에 원형 지오펜스를 건다.
 * - 장보기 시작(SHOPPING) 이후·취소·로그아웃이면 지운다.
 * - 진입하면 [GeofenceArrivalReceiver] 가 "매장에 도착했어요" 알림만 띄운다. arrive API 는 부르지 않는다(쇼퍼가 눌러야 시작, 서버가 좌표 재검증).
 * - Android 10 이상은 "위치 항상 허용"(백그라운드 위치)이 있어야 지오펜스를 걸 수 있다. 없으면 걸지 않고, 주문 화면이 열려 있는 동안의 위치 확인만 쓴다.
 * TODO(S02): 기기를 재부팅하면 지오펜스가 지워진다. BOOT_COMPLETED 에서 진행 중 주문을 다시 거는 것은 아직 없다.
 */
object StoreGeofence {
    private const val TAG = "StoreGeofence"

    /** 지오펜스가 남아 있어도 이 시간이 지나면 시스템이 지운다(취소 등으로 앱이 못 지운 경우 대비). */
    const val EXPIRATION_MS = 12L * 60 * 60 * 1000

    /** 진입 판정이 너무 잦지 않게 30초마다 확인한다(배터리). */
    private const val RESPONSIVENESS_MS = 30_000

    fun canRegister(context: Context): Boolean =
        context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || context.hasPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION))

    /** 주문 매장 둘레에 지오펜스를 건다. 매장 좌표를 모르거나 권한이 없으면 false. 같은 주문은 덮어쓴다. */
    fun register(context: Context, orderId: Long, storeName: String): Boolean {
        val store = StoreLocations.find(storeName) ?: return false.also { Log.w(TAG, "매장 좌표 없음: $storeName") }
        return registerAt(context, orderId, store.name, store.latitude, store.longitude, ARRIVAL_RADIUS_M.toFloat())
    }

    /** 좌표를 직접 받아 건다. 디버그 빌드의 기기 확인용 진입점도 이걸 쓴다. */
    @SuppressLint("MissingPermission") // canRegister 로 확인한다.
    fun registerAt(context: Context, orderId: Long, storeName: String, latitude: Double, longitude: Double, radiusM: Float): Boolean {
        if (!canRegister(context)) {
            Log.i(TAG, "위치 항상 허용이 없어 지오펜스를 걸지 않음(주문 화면이 열려 있는 동안만 감지) order=$orderId")
            return false
        }
        val geofence = Geofence.Builder()
            .setRequestId(GeofenceIds.encode(orderId, storeName))
            .setCircularRegion(latitude, longitude, radiusM)
            .setExpirationDuration(EXPIRATION_MS)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
            .setNotificationResponsiveness(RESPONSIVENESS_MS)
            .build()
        val request = GeofencingRequest.Builder()
            // 거는 순간 이미 매장 안이면 바로 알린다.
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(geofence)
            .build()
        return runCatching {
            LocationServices.getGeofencingClient(context).addGeofences(request, pendingIntent(context))
                .addOnSuccessListener { Log.i(TAG, "지오펜스 등록 order=$orderId store=$storeName r=${radiusM}m") }
                .addOnFailureListener { Log.w(TAG, "지오펜스 등록 실패 order=$orderId", it) }
            true
        }.getOrElse { Log.w(TAG, "지오펜스 등록 실패 order=$orderId", it); false }
    }

    /** 이 주문의 지오펜스를 지운다(없으면 아무 일도 없다). */
    fun remove(context: Context, orderId: Long) {
        val client = LocationServices.getGeofencingClient(context)
        // requestId 에 매장 이름이 들어가 있어 두 매장 모두의 id 로 지운다.
        val ids = StoreLocations.all.map { GeofenceIds.encode(orderId, it.name) }
        runCatching { client.removeGeofences(ids) }
    }

    /** 로그아웃 때 이 앱이 건 지오펜스를 모두 지운다. */
    fun removeAll(context: Context) {
        runCatching { LocationServices.getGeofencingClient(context).removeGeofences(pendingIntent(context)) }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GeofenceArrivalReceiver::class.java).setAction(GeofenceArrivalReceiver.ACTION)
        // Play services 가 진입 정보를 채워 넣어야 해서 MUTABLE 이어야 한다.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }
}

/** 지오펜스 requestId = "arrive|주문번호|매장 이름". 알림에 매장 이름을 쓰려고 같이 넣는다(순수 Kotlin, JVM 테스트 대상). */
object GeofenceIds {
    private const val PREFIX = "arrive"
    private const val SEP = '|'

    fun encode(orderId: Long, storeName: String): String = "$PREFIX$SEP$orderId$SEP${storeName.replace(SEP, ' ')}".take(100)

    /** 형식이 다르면 null. */
    fun decode(requestId: String): Pair<Long, String>? {
        val parts = requestId.split(SEP, limit = 3)
        if (parts.size != 3 || parts[0] != PREFIX) return null
        val orderId = parts[1].toLongOrNull() ?: return null
        return orderId to parts[2]
    }
}
