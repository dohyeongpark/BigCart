package com.bigcart.shopper.device

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import java.util.Locale

/*
 * S02 매장 도착 감지용 매장 좌표와 거리 계산(순수 Kotlin, JVM 테스트 대상).
 * 앱은 "매장 근처예요" 안내와 알림만 띄운다. 장보기 시작(SHOPPING) 여부는 [장보기 시작]을 누른 뒤 서버가 좌표를 다시 검증해 정한다.
 */

data class StorePoint(val name: String, val latitude: Double, val longitude: Double, val address: String)

/** 명세 4장 제안값: 매장 반경 200m 안이면 도착 안내. 최종 판단은 서버(arrive API). */
const val ARRIVAL_RADIUS_M = 200

object StoreLocations {
    // TODO(B-서버): 쇼퍼 주문 상세에 매장 좌표(storeLatitude·storeLongitude)가 오면 그 값을 쓴다. 지금은 GET /api/stores 의 두 매장 값(2026-12-20, SCRUM-87)을 고정. TODO(명세 9장)
    val all = listOf(
        StorePoint("코스트코 대구혁신도시점", 35.877005, 128.730747, "대구광역시 동구 첨단로 10"),
        StorePoint("코스트코 대구점", 35.90637, 128.618092, "대구광역시 북구 검단로 97"),
    )

    /** 주문의 storeName 으로 매장을 찾는다. "대구점"이 "대구혁신도시점"에 잘못 걸리지 않게 정확히 같은 이름을 먼저 본다. */
    fun find(storeName: String?): StorePoint? {
        val name = storeName?.trim().orEmpty()
        if (name.isEmpty()) return null
        return all.firstOrNull { it.name == name } ?: all.firstOrNull { name.contains(it.name) || it.name.contains(name) }
    }
}

/** 두 좌표 사이 직선 거리(m, 하버사인). */
fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
}

fun isNearStore(distanceM: Double?): Boolean = distanceM != null && distanceM <= ARRIVAL_RADIUS_M

/**
 * 매장 이동(ASSIGNED) 화면의 도착 안내 값. 표시용이고 장보기 시작 판단은 서버가 한다.
 * @param distanceM 위치를 아직 못 받았거나 매장 좌표를 모르면 null.
 */
data class ArrivalInfo(val store: StorePoint?, val distanceM: Double?, val locationAllowed: Boolean) {
    val near: Boolean get() = isNearStore(distanceM)
    val distanceText: String? get() = distanceM?.let(::formatDistance)
}

fun arrivalInfo(storeName: String?, latitude: Double?, longitude: Double?, locationAllowed: Boolean): ArrivalInfo {
    val store = StoreLocations.find(storeName)
    val d = if (store != null && latitude != null && longitude != null) {
        distanceMeters(latitude, longitude, store.latitude, store.longitude)
    } else null
    return ArrivalInfo(store, d, locationAllowed)
}

/** 850 → "850m", 1234 → "1.2km". */
fun formatDistance(meters: Double): String {
    val m = meters.roundToInt()
    return if (m < 1_000) "${m}m" else "${String.format(Locale.ROOT, "%.1f", m / 1_000.0)}km"
}
