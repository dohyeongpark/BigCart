package com.bigcart.customer.ui.store

import com.bigcart.customer.data.location.LatLng
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * 카카오 정적 지도(REST) 한 장의 중심·확대 단계와, 그 그림 위 표식 자리 계산(순수 Kotlin, JVM 테스트 대상).
 * https://developers.kakao.com/docs/ko/kakaomap/rest-api
 */

/** 지도 그림 한 장. 크기는 dp 이고 카카오가 2배 해상도로 준다. */
internal data class StaticMap(val center: LatLng, val level: Int, val width: Int, val height: Int) {
    val url: String
        get() = "https://dapi.kakao.com/v2/maps/staticmap?center=${center.longitude},${center.latitude}&size=${width}x$height&lv=$level&scale=2"

    /** 그림 가운데에서 [p] 까지의 거리(dp). 오른쪽·아래쪽이 +. */
    fun offsetOf(p: LatLng): Pair<Float, Float> {
        val (cx, cy) = toMeters(center)
        val (x, y) = toMeters(p)
        val metersPerDp = 2.0.pow(level - 3)
        return ((x - cx) / metersPerDp).toFloat() to ((cy - y) / metersPerDp).toFloat()
    }
}

private const val MIN_LEVEL = 5
private const val MAX_LEVEL = 15

/**
 * 모든 점이 가장자리에서 [marginX]·[marginY] dp 안쪽에 들어오는 가장 자세한 지도. 국내가 아닌 점이 있으면 null.
 * 중심에는 내 위치가 섞여 있어 소수점 셋째 자리(약 100m)로 반올림해 보낸다.
 */
internal fun staticMapFor(points: List<LatLng>, width: Int, height: Int, marginX: Int, marginY: Int): StaticMap? {
    if (points.isEmpty() || width <= marginX * 2 || height <= marginY * 2) return null
    if (points.any { it.latitude !in 33.0..39.0 || it.longitude !in 124.0..132.0 }) return null
    val center = LatLng(
        round3((points.maxOf { it.latitude } + points.minOf { it.latitude }) / 2),
        round3((points.maxOf { it.longitude } + points.minOf { it.longitude }) / 2),
    )
    val maps = (MIN_LEVEL..MAX_LEVEL).map { StaticMap(center, it, width, height) }
    return maps.firstOrNull { map ->
        points.all { p -> map.offsetOf(p).let { (x, y) -> abs(x) <= width / 2f - marginX && abs(y) <= height / 2f - marginY } }
    }
}

private fun round3(v: Double) = round(v * 1000) / 1000

/** 위경도를 카카오맵이 쓰는 횡축 메르카토르(GRS80, 동경 127도 기준) 미터 좌표(동쪽, 북쪽)로 바꾼다. */
private fun toMeters(p: LatLng): Pair<Double, Double> {
    val a = 6_378_137.0
    val f = 1 / 298.257222101
    val e2 = f * (2 - f)
    val ep2 = e2 / (1 - e2)
    val lat = Math.toRadians(p.latitude)
    val n = a / sqrt(1 - e2 * sin(lat).pow(2))
    val t = tan(lat).pow(2)
    val c = ep2 * cos(lat).pow(2)
    val d = Math.toRadians(p.longitude - 127.0) * cos(lat)
    val m = a * ((1 - e2 / 4 - 3 * e2 * e2 / 64) * lat - (3 * e2 / 8 + 3 * e2 * e2 / 32) * sin(2 * lat) + 15 * e2 * e2 / 256 * sin(4 * lat))
    val x = n * (d + (1 - t + c) * d.pow(3) / 6)
    val y = m + n * tan(lat) * (d * d / 2 + (5 - t + 9 * c) * d.pow(4) / 24)
    return x to y
}
