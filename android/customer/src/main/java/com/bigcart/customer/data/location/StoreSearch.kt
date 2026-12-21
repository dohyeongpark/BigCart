package com.bigcart.customer.data.location

import com.bigcart.core.network.dto.StoreDto
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * 매장 선택 화면의 검색·거리 정렬(순수 Kotlin, JVM 테스트 대상).
 * 거리는 안내용 직선 거리다. 배송 가능 여부(20km)는 배송지 좌표로 서버가 판단한다.
 */

/** 한 번에 보여 줄 매장 수. */
const val MAX_NEARBY_STORES = 5

/** @param distanceM 내 위치에서, [placeDistanceM] 은 검색한 동네에서 잰 직선 거리(m). 기준 위치를 모르면 null. */
data class NearbyStore(val store: StoreDto, val distanceM: Double? = null, val placeDistanceM: Double? = null)

/**
 * 매장 이름·주소로 찾는다. 띄어 쓴 낱말이 모두 들어 있어야 한다("대구 북구", "산격동").
 * "대구시"처럼 줄여 쓴 이름도 "대구광역시" 주소에서 찾는다. 빈 검색어는 전체.
 */
fun matchStores(stores: List<StoreDto>, query: String): List<StoreDto> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return stores
    return stores.filter { s ->
        val full = "${s.name} ${s.address}".lowercase()
        val text = "$full ${full.replace(Regex("광역시|특별자치시|특별시"), "시")}"
        val joined = text.replace(" ", "")
        words.all { it in text } || words.joinToString("") in joined
    }
}

/** 가까운 순 최대 [limit] 개. [place](검색한 동네)가 있으면 그곳, 없으면 [me] 기준. 둘 다 없으면 서버 순서 그대로. */
fun nearestStores(stores: List<StoreDto>, me: LatLng?, place: LatLng? = null, limit: Int = MAX_NEARBY_STORES): List<NearbyStore> =
    stores.map { s ->
        val at = LatLng(s.latitude, s.longitude)
        NearbyStore(s, me?.let { distanceMeters(it, at) }, place?.let { distanceMeters(it, at) })
    }.sortedBy { it.placeDistanceM ?: it.distanceM ?: 0.0 }.take(limit)

/** 두 좌표 사이 직선 거리(m, 하버사인). */
fun distanceMeters(a: LatLng, b: LatLng): Double {
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLng = Math.toRadians(b.longitude - a.longitude)
    val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLng / 2).pow(2)
    return 2 * 6_371_000.0 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

/** 850 → "850m", 1234 → "1.2km". */
fun formatDistance(meters: Double): String {
    val m = meters.roundToInt()
    return if (m < 1_000) "${m}m" else String.format(Locale.ROOT, "%.1fkm", m / 1_000.0)
}
