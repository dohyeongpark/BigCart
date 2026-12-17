package com.bigcart.shopper.device

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import com.bigcart.core.R as CoreR

/*
 * F18 길 찾기(지도 앱 Intent)와 S02 매장 도착 감지(화면이 열려 있는 동안 위치 갱신 → 200m 안이면 알림).
 * 앱이 꺼져 있을 때는 StoreGeofence.kt 의 지오펜스(위치 항상 허용 필요)가 감지한다.
 */

/** 지도 앱으로 장소를 연다. 지도 앱이 없으면 웹 지도로. */
fun openMap(context: Context, label: String, address: String? = null) {
    val query = listOfNotNull(label.takeIf { it.isNotBlank() }, address?.takeIf { it.isNotBlank() }).joinToString(" ")
    if (query.isBlank()) {
        Toast.makeText(context, "주소 정보가 없어요.", Toast.LENGTH_SHORT).show()
        return
    }
    val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}"))
    try {
        context.startActivity(geo)
    } catch (_: ActivityNotFoundException) {
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(query)}"))
        runCatching { context.startActivity(web) }
            .onFailure { Toast.makeText(context, "지도 앱을 열 수 없어요.", Toast.LENGTH_SHORT).show() }
    }
}

fun Context.hasLocationPermission() =
    hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) || hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)

/**
 * [active] 인 동안 위치를 받아 최신 값을 돌려준다(5초·10m 간격). 화면을 벗어나면 멈춘다.
 * 권한을 새로 받은 뒤 다시 시작하려면 [restartKey] 를 바꾼다.
 */
@SuppressLint("MissingPermission")
@Composable
fun rememberLocationUpdates(active: Boolean, restartKey: Any? = null): Location? {
    val context = LocalContext.current
    var last by remember { mutableStateOf<Location?>(null) }
    DisposableEffect(active, restartKey) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (!active || lm == null || !context.hasLocationPermission()) return@DisposableEffect onDispose { }
        val listener = LocationListenerCompat { last = it }
        val request = LocationRequestCompat.Builder(5_000L).setMinUpdateDistanceMeters(10f)
            .setQuality(LocationRequestCompat.QUALITY_BALANCED_POWER_ACCURACY).build()
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        providers.forEach { p ->
            runCatching { lm.getLastKnownLocation(p) }.getOrNull()?.let { if (last == null) last = it }
            runCatching { LocationManagerCompat.requestLocationUpdates(lm, p, request, ContextCompat.getMainExecutor(context), listener) }
        }
        onDispose { runCatching { LocationManagerCompat.removeUpdates(lm, listener) } }
    }
    return last
}

/** 알림을 눌러 앱을 열 때 바로 열 쇼퍼 주문 번호(Long). app 의 MainActivity 가 읽어 주문 화면으로 보낸다. */
const val EXTRA_OPEN_SHOPPER_ORDER = "com.bigcart.extra.OPEN_SHOPPER_ORDER"

/**
 * "매장에 도착했어요 · 장보기를 시작할까요?" 알림. 누르면 그 주문 화면을 연다.
 * 주문 화면이 열려 있을 때의 위치 확인과 지오펜스([GeofenceArrivalReceiver]) 둘 다 이 함수를 쓰고, 알림 id 가 같아 겹쳐 울리지 않는다.
 */
fun notifyArrival(context: Context, orderId: Long, storeName: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    manager.createNotificationChannel(
        NotificationChannel(ORDER_CHANNEL, context.getString(CoreR.string.fcm_channel_order), NotificationManager.IMPORTANCE_DEFAULT),
    )
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        ?.putExtra(EXTRA_OPEN_SHOPPER_ORDER, orderId)
    val content = launch?.let {
        PendingIntent.getActivity(context, orderId.toInt(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    val notification = NotificationCompat.Builder(context, ORDER_CHANNEL)
        .setSmallIcon(android.R.drawable.ic_dialog_map) // TODO: 앱 아이콘으로 교체
        .setContentTitle("매장에 도착했어요 · 장보기를 시작할까요?")
        .setContentText("$storeName · 주문 #$orderId")
        .setContentIntent(content)
        .setAutoCancel(true)
        .build()
    runCatching { NotificationManagerCompat.from(context).notify(ARRIVAL_NOTIFICATION_BASE + orderId.toInt(), notification) }
}

/** core 의 FCM 주문 알림 채널(BigCartMessagingService.CHANNEL_ORDER)과 같은 id. Firebase 클래스를 shopper 에 끌어오지 않으려고 값만 맞춘다. */
private const val ORDER_CHANNEL = "order"

/** FCM 알림 id(orderId)와 겹치지 않게 띄운다. */
private const val ARRIVAL_NOTIFICATION_BASE = 700_000
