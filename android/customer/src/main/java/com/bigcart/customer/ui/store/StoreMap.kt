package com.bigcart.customer.ui.store

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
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
import kotlin.math.cos
import kotlin.math.max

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

/**
 * 매장과 내 위치를 보여 주는 카카오 지도. 지도 그림만 카카오에서 받고 표식은 앱이 그 위에 그린다.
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
        val map = if (key.isBlank() || LocalInspectionMode.current) {
            null
        } else {
            remember(points, width, height) {
                // 아래 여백에는 왼쪽 아래 카카오 로고가 가려지지 않을 자리도 넣는다.
                staticMapFor(points, width.value.toInt(), height.value.toInt(), PIN_WIDTH / 2, PIN_HEIGHT + BcSpace.sm)
            }
        }
        var failed by remember(map) { mutableStateOf(false) }
        val spots: List<Pair<Dp, Dp>>
        if (map != null && !failed) {
            KakaoMapImage(map, key, onError = { failed = true }, Modifier.fillMaxSize())
            spots = points.map { p -> map.offsetOf(p).let { (x, y) -> x.dp to y.dp } }
        } else {
            SketchBackground()
            // 가로·세로 같은 축척을 지키려고 남는 길이가 짧은 쪽에 맞춘다.
            val side = minOf(width - PIN_WIDTH.dp, height - (PIN_HEIGHT * 2).dp)
            spots = projectToUnit(points).map { (x, y) -> side * (x - 0.5f) to side * (y - 0.5f) }
        }
        if (me != null) MyPin(Modifier.pin(width, height, spots.last()))
        stores.forEachIndexed { i, store ->
            StorePin(store, store.id == selectedId, Modifier.pin(width, height, spots[i]).clickable(onClickLabel = "매장 고르기") { onSelect(store.id) })
        }
    }
}

/** 카카오 정적 지도 그림. 디스크에는 남기지 않고 앱이 켜져 있는 동안만 메모리에 둔다. */
@Composable
private fun KakaoMapImage(map: StaticMap, key: String, onError: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(map, key) {
        ImageRequest.Builder(context)
            .data(map.url)
            .httpHeaders(NetworkHeaders.Builder().set("Authorization", "KakaoAK $key").build())
            .diskCachePolicy(CachePolicy.DISABLED)
            .build()
    }
    AsyncImage(request, "매장 주변 지도", modifier, contentScale = ContentScale.FillBounds, onError = { onError() })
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
