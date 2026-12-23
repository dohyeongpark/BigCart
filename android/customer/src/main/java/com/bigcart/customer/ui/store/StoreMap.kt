package com.bigcart.customer.ui.store

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.bigcart.core.BuildConfig
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.location.LatLng
import kotlin.math.absoluteValue
import kotlin.math.cos
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 좌표를 0~1 비율(왼쪽 위가 0,0 · 위가 북쪽)로 바꾼다. 점이 모두 들어오고 가로·세로 축척이 같다. */
internal fun projectToUnit(points: List<LatLng>): List<Pair<Float, Float>> {
    if (points.isEmpty()) return emptyList()
    val midLat = (points.maxOf { it.latitude } + points.minOf { it.latitude }) / 2
    val midLng = (points.maxOf { it.longitude } + points.minOf { it.longitude }) / 2
    val k = cos(Math.toRadians(midLat))
    val xs = points.map { (it.longitude - midLng) * k }
    val ys = points.map { midLat - it.latitude }
    // 점이 하나이거나 모두 같은 곳이면 가운데에 둔다.
    val span = max(xs.max() - xs.min(), ys.max() - ys.min()).takeIf { it > 1e-9 } ?: 1.0
    return xs.zip(ys) { x, y -> (0.5 + x / span).toFloat() to (0.5 + y / span).toFloat() }
}

/** 표식(아이콘 32 + 이름 한 줄)이 차지하는 크기(dp). 표식이 지도 밖으로 나가지 않게 여백을 잡는 데 쓴다. */
private const val PIN_WIDTH = 112
private const val PIN_ICON = 32
private const val PIN_HEIGHT = 52

/** 처음 보이는 표식과 겹치지 않게 지도 위쪽 여백에 들어가는 크기(dp). */
private const val ZOOM_BUTTON = 40

/**
 * 매장과 내 위치를 보여 주는 카카오 지도. 지도 그림만 카카오에서 받고 표식은 앱이 그 위에 그린다.
 * 한 손가락으로 끌고, 두 손가락이나 +·− 버튼으로 확대·축소한다. 손을 떼면 그 자리의 그림을 한 장 새로 받는다.
 * 키(local.properties 의 kakao.restApiKey)가 없거나 지도를 못 받으면 방향·거리 비율만 맞는 약도를 보여 준다.
 */
@Composable
fun StoreMap(stores: List<StoreDto>, selectedId: Long, me: LatLng?, onSelect: (Long) -> Unit, modifier: Modifier = Modifier) {
    val points = stores.map { LatLng(it.latitude, it.longitude) } + listOfNotNull(me)
    BoxWithConstraints(modifier.clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.GreenSurface)) {
        val width = maxWidth
        val height = maxHeight
        val key = BuildConfig.KAKAO_REST_API_KEY
        // 미리보기·스냅샷에서는 네트워크를 쓰지 않는다.
        val fit = if (key.isBlank() || LocalInspectionMode.current) {
            null
        } else {
            remember(points, width, height) {
                // 아래 여백에는 왼쪽 아래 카카오 로고가 가려지지 않을 자리도 넣는다.
                staticMapFor(points, width.value.toInt(), height.value.toInt(), PIN_WIDTH / 2, PIN_HEIGHT + BcSpace.sm)
            }
        }
        val scope = rememberCoroutineScope()
        val view = if (fit == null) null else remember(stores, width, height) { MapViewState(fit, scope) }
        // 내 위치가 바뀌면 다시 맞추되, 손으로 움직인 뒤에는 보던 자리를 그대로 둔다.
        if (view != null && fit != null) LaunchedEffect(view, fit) { view.refit(fit) }

        val live = view?.takeIf { !it.failed }
        // 표식 위에서 시작한 손짓도 지도를 움직이게 표식까지 함께 감싼다.
        Box(if (live != null) Modifier.fillMaxSize().mapGestures(live) else Modifier.fillMaxSize()) {
            if (live != null) KakaoMap(live, key) else SketchBackground()
            Pins(stores, selectedId, me, points, width, height, live, onSelect)
        }
        if (live != null) {
            ZoomButtons(live, Modifier.align(Alignment.TopEnd).padding(BcSpace.sm.dp))
            // 목록에서 고른 매장이 지도 밖에 있으면 그 매장으로 옮긴다.
            LaunchedEffect(live, selectedId) {
                stores.find { it.id == selectedId }?.let { live.reveal(LatLng(it.latitude, it.longitude)) }
            }
        }
    }
}

/** 지도의 시점과 받아 둔 그림. 움직이는 동안에는 [shown] 을 옮기고 키워서 보여 주고, 멈추면 [target] 을 받아 바꾼다. */
@Stable
private class MapViewState(initial: StaticMap, private val scope: CoroutineScope) {
    var camera by mutableStateOf(initial.camera)
        private set
    var target by mutableStateOf(initial)
        private set
    var shown by mutableStateOf<StaticMap?>(null)
        private set
    var level by mutableIntStateOf(initial.level)
        private set

    /** 그림을 한 장도 못 받았다. 약도를 보여 준다. */
    var failed by mutableStateOf(false)
        private set
    private var touched = false
    private var settling: Job? = null

    fun refit(fit: StaticMap) {
        if (touched || fit == target) return
        camera = fit.camera
        level = fit.level
        target = fit
        failed = false
    }

    fun begin() {
        touched = true
        settling?.cancel()
    }

    fun move(zoom: Float, pan: Offset, focus: Offset) {
        camera = camera.moved(zoom, pan.x, pan.y, focus.x, focus.y)
    }

    fun end(focus: Offset) = settle(camera.settled(level, focus.x, focus.y, target.width, target.height))

    /** [step] 이 -1 이면 한 단계 확대, 1 이면 한 단계 축소. */
    fun zoom(step: Int) {
        begin()
        val next = (level + step).coerceIn(MIN_ZOOM_LEVEL, MAX_LEVEL)
        settle(camera.toMap(next, target.width, target.height))
    }

    fun reveal(p: LatLng) {
        val (x, y) = camera.offsetOf(p)
        if (x.absoluteValue <= (target.width - PIN_ICON) / 2 && y.absoluteValue <= (target.height - PIN_ICON) / 2) return
        begin()
        settle(StaticMap(p, level, target.width, target.height))
    }

    /** 짧게 움직여 [map] 에 맞춘 뒤 받는다. +·− 를 빠르게 여러 번 누르면 마지막 것만 받는다. */
    private fun settle(map: StaticMap) {
        val from = camera
        val to = map.camera
        level = map.level
        settling = scope.launch {
            animate(0f, 1f, animationSpec = tween(SETTLE_MILLIS)) { t, _ ->
                camera = MapCamera(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t, from.level + (to.level - from.level) * t)
            }
            camera = to
            target = map
        }
    }

    fun onLoaded(map: StaticMap) {
        if (map == target) shown = map
    }

    /** 새 그림을 못 받으면 받아 둔 그림을 늘려서 계속 보여 준다. 다시 움직이면 또 받는다. */
    fun onError(map: StaticMap) {
        if (map != target) return
        shown?.let { target = it } ?: run { failed = true }
    }
}

private const val SETTLE_MILLIS = 180

/** 끌기와 두 손가락 확대·축소. 살짝 누른 것은 표식 누르기로 남겨 둔다. */
private fun Modifier.mapGestures(view: MapViewState) = pointerInput(view) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        val middle = Offset(size.width / 2f, size.height / 2f)
        var started = false
        var zoomSum = 1f
        var panSum = Offset.Zero
        var focus = Offset.Zero
        do {
            val event = awaitPointerEvent()
            if (!started && event.changes.any { it.isConsumed }) break
            val zoom = event.calculateZoom()
            val pan = event.calculatePan()
            if (!started) {
                zoomSum *= zoom
                panSum += pan
                val zoomMotion = (1 - zoomSum).absoluteValue * event.calculateCentroidSize(useCurrent = false)
                if (zoomMotion > viewConfiguration.touchSlop || panSum.getDistance() > viewConfiguration.touchSlop) {
                    started = true
                    view.begin()
                }
            }
            if (started) {
                val centroid = event.calculateCentroid(useCurrent = false)
                if (centroid != Offset.Unspecified) {
                    val at = (centroid - middle) / density
                    // 두 손가락을 차례로 떼면 마지막엔 하나만 남는다. 단계를 맞추는 기준은 두 손가락 사이로 남겨 둔다.
                    if (event.changes.count { it.pressed && it.previousPressed } > 1) focus = at
                    view.move(zoom, pan / density, at)
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (started) view.end(focus)
    }
}

/** 새 그림이 올 때까지 받아 둔 그림을 아래에 깔아 둔다. */
@Composable
private fun KakaoMap(view: MapViewState, apiKey: String) {
    listOfNotNull(view.shown, view.target).distinct().forEach { map ->
        key(map) {
            KakaoMapImage(
                map, apiKey, onLoaded = { view.onLoaded(map) }, onError = { view.onError(map) },
                Modifier.fillMaxSize().graphicsLayer {
                    val (x, y) = view.camera.offsetOf(map.camera)
                    val scale = view.camera.scaleOf(map.camera)
                    translationX = x.dp.toPx()
                    translationY = y.dp.toPx()
                    scaleX = scale
                    scaleY = scale
                },
            )
        }
    }
}

/** 카카오 정적 지도 그림. 디스크에는 남기지 않고 앱이 켜져 있는 동안만 메모리에 둔다. */
@Composable
private fun KakaoMapImage(map: StaticMap, apiKey: String, onLoaded: () -> Unit, onError: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(map, apiKey) {
        ImageRequest.Builder(context)
            .data(map.url)
            .httpHeaders(NetworkHeaders.Builder().set("Authorization", "KakaoAK $apiKey").build())
            .diskCachePolicy(CachePolicy.DISABLED)
            .build()
    }
    AsyncImage(request, "매장 주변 지도", modifier, contentScale = ContentScale.FillBounds, onSuccess = { onLoaded() }, onError = { onError() })
}

@Composable
private fun ZoomButtons(view: MapViewState, modifier: Modifier) {
    Row(modifier.clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Background).border(1.dp, BcColor.Line, RoundedCornerShape(BcRadius.card.dp))) {
        ZoomButton(BcIcons.zoomOut, "지도 축소", enabled = view.level < MAX_LEVEL) { view.zoom(1) }
        ZoomButton(BcIcons.zoomIn, "지도 확대", enabled = view.level > MIN_ZOOM_LEVEL) { view.zoom(-1) }
    }
}

@Composable
private fun ZoomButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(ZOOM_BUTTON.dp).clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (enabled) BcColor.Text else BcColor.Line, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun Pins(
    stores: List<StoreDto>, selectedId: Long, me: LatLng?, points: List<LatLng>, width: Dp, height: Dp, view: MapViewState?, onSelect: (Long) -> Unit,
) {
    val spots: List<Pair<Dp, Dp>> = if (view != null) {
        points.map { p -> view.camera.offsetOf(p).let { (x, y) -> x.dp to y.dp } }
    } else {
        // 가로·세로 같은 축척을 지키려고 남는 길이가 짧은 쪽에 맞춘다.
        val side = minOf(width - PIN_WIDTH.dp, height - (PIN_HEIGHT * 2).dp)
        projectToUnit(points).map { (x, y) -> side * (x - 0.5f) to side * (y - 0.5f) }
    }
    // 지도를 옮겨 화면 밖으로 나간 표식은 그리지 않는다.
    fun visible(spot: Pair<Dp, Dp>) = spot.first.value.absoluteValue < (width.value + PIN_WIDTH) / 2 && spot.second.value.absoluteValue < height.value / 2 + PIN_HEIGHT
    if (me != null && visible(spots.last())) MyPin(Modifier.pin(width, height, spots.last()))
    stores.forEachIndexed { i, store ->
        if (visible(spots[i])) {
            StorePin(
                store, store.id == selectedId,
                Modifier.pin(width, height, spots[i]).clickable(onClickLabel = "매장 고르기") { onSelect(store.id) },
            )
        }
    }
}

@Composable
private fun BoxScope.SketchBackground() {
    Canvas(Modifier.fillMaxSize()) {
        val step = 32.dp.toPx()
        val line = 2.dp.toPx()
        var x = step
        while (x < size.width) { drawLine(BcColor.Background, Offset(x, 0f), Offset(x, size.height), line); x += step }
        var y = step
        while (y < size.height) { drawLine(BcColor.Background, Offset(0f, y), Offset(size.width, y), line); y += step }
    }
    Text("약도 · 위쪽이 북쪽", style = BcType.caption11, color = BcColor.Sub, modifier = Modifier.align(Alignment.BottomEnd).padding(BcSpace.sm.dp))
}

@Composable
private fun MyPin(modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(PIN_ICON.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(BcColor.Background))
            Box(Modifier.size(BcSpace.md.dp).clip(CircleShape).background(BcColor.Accent))
        }
        PinLabel("내 위치", BcColor.Text)
    }
}

@Composable
private fun StorePin(store: StoreDto, selected: Boolean, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(PIN_ICON.dp).clip(CircleShape).background(if (selected) BcColor.Primary else BcColor.Background)
                .border(1.dp, BcColor.Primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(BcIcons.store, null, tint = if (selected) BcColor.OnPrimary else BcColor.Primary, modifier = Modifier.size(20.dp)) }
        PinLabel(store.name.removePrefix("코스트코 "), if (selected) BcColor.Primary else BcColor.Text)
    }
}

/** 지도 글자와 겹쳐도 읽히게 흰 바탕을 깐다. */
@Composable
private fun PinLabel(text: String, color: Color) {
    Text(
        text, style = BcType.label12, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(BcSpace.xs.dp)).background(BcColor.Background).padding(horizontal = BcSpace.xs.dp),
    )
}

/** 표식 아이콘의 가운데가 지도 가운데에서 [spot] 만큼 떨어진 자리에 오게 놓는다. */
private fun Modifier.pin(width: Dp, height: Dp, spot: Pair<Dp, Dp>) = this
    .offset(x = width / 2 + spot.first - (PIN_WIDTH / 2).dp, y = height / 2 + spot.second - (PIN_ICON / 2).dp)
    .width(PIN_WIDTH.dp)
