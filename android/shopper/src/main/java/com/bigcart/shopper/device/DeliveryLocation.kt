package com.bigcart.shopper.device

import android.content.Context
import android.content.Intent
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.shopper.data.repository.ShopperRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import javax.inject.Inject

/*
 * 배송 중 쇼퍼 위치 보내기. 고객 주문 상세의 배달 현황(쇼퍼가 몇 % 왔는지)을 서버가 계산하는 데 쓴다.
 * 켜는 것은 앱이 배송 중인 주문을 봤을 때(DeliveryLocationStarter), 끄는 것은 서버가 "배송 중인 주문이 없다"고 답했을 때다.
 * 위치를 못 보내도 배달은 그대로 진행되고, 고객 화면은 서버가 시간으로 추정한 위치를 보여 준다.
 */

/** 배송 중 위치 보내기를 켠다. 이미 켜져 있거나 위치 권한이 없으면 아무 일도 하지 않는다. */
fun interface DeliveryLocationStarter {
    fun start()
}

/** 기기가 마지막으로 얻은 위치. [atMs] 는 얻은 시각(부팅 뒤 지난 ms), [accuracyM] 는 오차 반경(m, 모르면 아주 큰 값). */
data class DeviceFix(val latitude: Double, val longitude: Double, val atMs: Long, val accuracyM: Float = 0f) {
    companion object {
        /** 이 오차 안이면 GPS 수준으로 보고 늘 최신 값으로 바꾼다. */
        const val GOOD_ACCURACY_M = 50f

        /** 정확한 위치가 이만큼 끊기면 덜 정확한 위치(기지국·와이파이)라도 받는다. */
        const val KEEP_ACCURATE_MS = 15_000L
    }
}

/**
 * 지금 가진 위치와 새로 온 위치 가운데 서버로 보낼 것. GPS 와 기지국 위치가 번갈아 오는데,
 * 오차가 1km 를 넘기도 하는 기지국 위치가 방금 받은 GPS 위치를 덮으면 고객 화면의 쇼퍼가 앞뒤로 튄다.
 */
fun DeviceFix?.orNewer(new: DeviceFix): DeviceFix = when {
    this == null -> new
    new.accuracyM <= DeviceFix.GOOD_ACCURACY_M || new.accuracyM <= accuracyM -> new
    new.atMs - atMs > DeviceFix.KEEP_ACCURATE_MS -> new
    else -> this
}

/**
 * 위치를 보내는 순서(기기 기능이 없는 순수 로직이라 JVM 테스트한다).
 * [INTERVAL_MS] 마다 가장 최근 위치를 보낸다. 위치가 없거나 [STALE_MS] 보다 오래됐으면 좌표 없이 보내고, 그동안 서버는 시간으로 추정한다.
 * 서버가 배송 중인 주문이 없다고 답하거나, 다시 보내도 소용없는 오류(로그아웃 등)면 끝난다. 네트워크·서버 오류는 다음 차례에 다시 보낸다.
 *
 * @param latest 기기가 마지막으로 얻은 위치. 아직 없으면 null
 * @param nowMs 지금 시각(부팅 뒤 지난 ms). [DeviceFix.atMs] 와 같은 시계
 */
class DeliveryLocationReporter(
    private val repo: ShopperRepository,
    private val latest: () -> DeviceFix?,
    private val nowMs: () -> Long,
) {
    suspend fun run() {
        val startedAt = nowMs()
        while (nowMs() - startedAt < MAX_RUN_MS) {
            val fix = latest()?.takeIf { nowMs() - it.atMs <= STALE_MS }
            val result = repo.reportLocation(fix?.latitude, fix?.longitude)
            if (result.getOrNull() == false) return
            if (result.isFailure && (result.exceptionOrNull() as? ApiException)?.code !in RETRYABLE) return
            delay(INTERVAL_MS)
        }
    }

    companion object {
        /** 고객 주문 상세가 10초마다 다시 조회하는 것에 맞췄다. */
        const val INTERVAL_MS = 10_000L

        /** 이보다 오래된 위치는 지금 위치로 보내지 않는다(터널·실내에서 신호가 끊긴 경우). */
        const val STALE_MS = 30_000L

        /** 배달이 끝나지 않은 주문이 남아 있어도 이 시간이 지나면 멈춘다(배터리 보호). 앱을 다시 열면 다시 켜진다. */
        const val MAX_RUN_MS = 6 * 60 * 60 * 1000L

        private val RETRYABLE = setOf(ApiErrorCode.NETWORK, ApiErrorCode.INTERNAL_ERROR)
    }
}

/** [DeliveryLocationService] 를 켜는 실제 구현. */
class ServiceDeliveryLocationStarter @Inject constructor(
    @ApplicationContext private val context: Context,
) : DeliveryLocationStarter {
    override fun start() {
        if (DeliveryLocationService.running || !context.hasLocationPermission()) return
        // 서비스는 앱이 화면에 보일 때만 시작할 수 있다. 백그라운드에서 불리면(FCM 재조회 등) 시스템이 막고, 다음에 화면을 열 때 켜진다.
        runCatching { context.startService(Intent(context, DeliveryLocationService::class.java)) }
    }
}
