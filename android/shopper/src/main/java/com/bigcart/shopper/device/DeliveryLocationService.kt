package com.bigcart.shopper.device

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import com.bigcart.shopper.data.repository.ShopperRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 배송 중인 동안 쇼퍼 위치를 서버로 보내는 포그라운드 서비스. 운전 중에는 지도 앱이 앞에 있어서 화면이 아니라 서비스가 보낸다.
 * 보내는 동안 "배달 중 · 위치를 보내고 있어요" 알림이 떠 있고, 서버가 배송 중인 주문이 없다고 답하면 스스로 꺼진다.
 * 시작은 [DeliveryLocationStarter] 로만 한다. 위치 권한은 매장 도착 확인 때 받은 "앱 사용 중 허용"이면 된다.
 */
@AndroidEntryPoint
class DeliveryLocationService : Service() {
    @Inject lateinit var repo: ShopperRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var latest: DeviceFix? = null
    private val listener = LocationListenerCompat {
        val accuracy = if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE
        latest = latest.orNewer(DeviceFix(it.latitude, it.longitude, it.elapsedRealtimeNanos / 1_000_000, accuracy))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (job?.isActive == true) return START_NOT_STICKY
        // 권한이 없거나 시스템이 포그라운드 전환을 막으면(앱이 화면에 없을 때) 그만둔다.
        if (!hasLocationPermission() || !showOngoingNotification()) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        listenToLocation()
        job = scope.launch {
            DeliveryLocationReporter(repo, { latest }, SystemClock::elapsedRealtime).run()
            stopSelf()
        }
        // 시스템이 프로세스를 죽인 뒤 화면 없이 다시 살리면 포그라운드로 올릴 수 없어서 다시 시작하지 않는다.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        (getSystemService(Context.LOCATION_SERVICE) as? LocationManager)?.let { lm ->
            runCatching { LocationManagerCompat.removeUpdates(lm, listener) }
        }
        super.onDestroy()
    }

    private fun showOngoingNotification(): Boolean = runCatching {
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }.isSuccess

    private fun notification(): Notification {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW).setName("배달 중 위치 공유").build(),
        )
        val launch = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        val content = launch?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation) // TODO: 앱 아이콘으로 교체
            .setContentTitle("배달 중 · 위치를 보내고 있어요")
            .setContentText("고객에게 배달 현황을 보여 주는 데만 써요. 배달을 마치면 꺼져요.")
            .setContentIntent(content)
            .setOngoing(true)
            .build()
    }

    /** GPS 와 네트워크 위치를 5초마다 받는다. 멈춰 있을 때도 받아야 신호가 끊긴 것과 구분된다. */
    @SuppressLint("MissingPermission")
    private fun listenToLocation() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        val request = LocationRequestCompat.Builder(LOCATION_INTERVAL_MS).setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY).build()
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            .forEach { provider ->
                runCatching { LocationManagerCompat.requestLocationUpdates(lm, provider, request, ContextCompat.getMainExecutor(this), listener) }
            }
    }

    companion object {
        /** 서비스가 떠 있다. 같은 프로세스 안에서 두 번 켜지 않으려고 본다. */
        @Volatile
        var running = false
            private set

        private const val CHANNEL_ID = "bigcart_delivery_location"
        private const val LOCATION_INTERVAL_MS = 5_000L

        /** FCM 알림 id(orderId)·도착 알림(700_000 + orderId)과 겹치지 않는 값. */
        private const val NOTIFICATION_ID = 800_000
    }
}
