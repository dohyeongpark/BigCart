package com.bigcart.customer.ui.store

import com.bigcart.customer.data.location.LatLng
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * 카카오 정적 지도(REST) 한 장의 중심·확대 단계와, 손으로 움직인 시점과 표식 자리 계산(순수 Kotlin, JVM 테스트 대상).
 * https://developers.kakao.com/docs/ko/kakaomap/rest-api
 */

/** 지도 그림 한 장. 크기는 dp 이고 카카오가 2배 해상도로 준다. */
internal data class StaticMap(val center: LatLng, val level: Int, val width: Int, val height: Int) {
    val url: String
        get() = "https://dapi.kakao.com/v2/maps/staticmap?center=${center.longitude},${center.latitude}&size=${width}x$height&lv=$level&scale=2"

    /** 이 그림이 화면에 꼭 맞게 보이는 시점. */
    val camera: MapCamera = toMeters(center).let { (x, y) -> MapCamera(x, y, level.toDouble()) }

    /** 그림 가운데에서 [p] 까지의 거리(dp). 오른쪽·아래쪽이 +. */
    fun offsetOf(p: LatLng): Pair<Float, Float> = camera.offsetOf(p)
}

/** 지금 보고 있는 시점. 가운데 자리(m)와 확대 단계이고, 손가락으로 움직이는 동안에는 단계가 소수가 된다. */
internal data class MapCamera(val x: Double, val y: Double, val level: Double) {
    private val metersPerDp get() = 2.0.pow(level - 3)

    /** 화면 가운데에서 [p] 까지의 거리(dp). 오른쪽·아래쪽이 +. */
    fun offsetOf(p: LatLng): Pair<Float, Float> = toMeters(p).let { (px, py) -> offsetOf(px, py) }

    /** 다른 시점으로 받은 그림을 지금 시점에 맞춰 놓을 자리(dp). */
    fun offsetOf(other: MapCamera): Pair<Float, Float> = offsetOf(other.x, other.y)

    /** 다른 시점으로 받은 그림을 지금 시점에 맞춰 키우는 배율. */
    fun scaleOf(other: MapCamera): Float = 2.0.pow(other.level - level).toFloat()

    private fun offsetOf(px: Double, py: Double) = ((px - x) / metersPerDp).toFloat() to ((y - py) / metersPerDp).toFloat()

    /**
     * [zoom] 배로 키우고 [panX]·[panY] dp 만큼 끈 시점. 화면 가운데에서 [focusX]·[focusY] dp 떨어진 곳(두 손가락 사이)이 손가락을 따라간다.
     */
    fun moved(zoom: Float = 1f, panX: Float = 0f, panY: Float = 0f, focusX: Float = 0f, focusY: Float = 0f): MapCamera {
        val newLevel = (level - log2(zoom.toDouble())).coerceIn(MIN_ZOOM_LEVEL.toDouble(), MAX_LEVEL.toDouble())
        val newMetersPerDp = 2.0.pow(newLevel - 3)
        return MapCamera(
            x = (x + focusX * metersPerDp - (focusX + panX) * newMetersPerDp).coerceIn(KOREA_X),
            y = (y - focusY * metersPerDp + (focusY + panY) * newMetersPerDp).coerceIn(KOREA_Y),
            level = newLevel,
        )
    }

    /**
     * 손을 뗐을 때 새로 받을 지도. 카카오 지도는 단계가 정수라서 [startLevel] 에서 조금만 벌리거나 오므려도 그 방향의 다음 단계로 간다.
     */
    fun settled(startLevel: Int, focusX: Float, focusY: Float, width: Int, height: Int): StaticMap {
        val change = level - startLevel
        val target = when {
            change > SNAP -> maxOf(startLevel + 1, level.roundToInt())
            change < -SNAP -> minOf(startLevel - 1, level.roundToInt())
            else -> startLevel
        }.coerceIn(MIN_ZOOM_LEVEL, MAX_LEVEL)
        return moved(zoom = 2.0.pow(level - target).toFloat(), focusX = focusX, focusY = focusY).toMap(target, width, height)
    }

    fun toMap(level: Int, width: Int, height: Int): StaticMap = StaticMap(toLatLng(x, y), level, width, height)
}

/** 처음 보여 줄 때는 5단계보다 가까이 가지 않는다. 손으로는 1단계(가장 가까이)까지 키울 수 있다. */
private const val MIN_LEVEL = 5
internal const val MIN_ZOOM_LEVEL = 1
internal const val MAX_LEVEL = 14

/** 이 값(단계)보다 많이 벌리거나 오므리면 다음 단계로 넘어간다. 0.2단계는 약 1.15배다. */
private const val SNAP = 0.2

/** 지도를 끌 수 있는 범위(m). 국내를 벗어나면 빈 그림이 온다. */
private val KOREA_X = -300_000.0..500_000.0
private val KOREA_Y = 3_650_000.0..4_330_000.0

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

/** [toMeters] 의 반대. 어림값에서 시작해 차이만큼 고치기를 되풀이한다. 카카오에 보내는 값이라 소수점 여섯째 자리(약 0.1m)로 맞춘다. */
private fun toLatLng(x: Double, y: Double): LatLng {
    var p = LatLng(36.0, 127.0)
    repeat(8) {
        val (px, py) = toMeters(p)
        p = LatLng(p.latitude + (y - py) / 111_000, p.longitude + (x - px) / (111_320 * cos(Math.toRadians(p.latitude))))
    }
    return LatLng(round(p.latitude * 1e6) / 1e6, round(p.longitude * 1e6) / 1e6)
}
