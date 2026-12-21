package com.bigcart.customer.ui.store

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

/** 표식(아이콘 32 + 이름 한 줄)이 차지하는 크기(dp). 표식이 약도 밖으로 나가지 않게 여백을 잡는 데 쓴다. */
private const val PIN_WIDTH = 112
private const val PIN_ICON = 32
private const val PIN_HEIGHT = 52

/**
 * 매장과 내 위치의 방향·거리 비율을 보여 주는 약도. 지도 서버를 쓰지 않아 위치가 기기 밖으로 나가지 않는다.
 * TODO: 지도 SDK 키를 받으면 이 컴포저블 안만 실제 지도로 바꾼다.
 */
@Composable
fun StoreMap(stores: List<StoreDto>, selectedId: Long, me: LatLng?, onSelect: (Long) -> Unit, modifier: Modifier = Modifier) {
    val spots = projectToUnit(stores.map { LatLng(it.latitude, it.longitude) } + listOfNotNull(me))
    BoxWithConstraints(modifier.clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.GreenSurface)) {
        val width = maxWidth
        val height = maxHeight
        Canvas(Modifier.fillMaxSize()) {
            val step = 32.dp.toPx()
            val line = 2.dp.toPx()
            var x = step
            while (x < size.width) { drawLine(BcColor.Background, Offset(x, 0f), Offset(x, size.height), line); x += step }
            var y = step
            while (y < size.height) { drawLine(BcColor.Background, Offset(0f, y), Offset(size.width, y), line); y += step }
        }
        // 가로·세로 같은 축척을 지키려고 남는 길이가 짧은 쪽에 맞춘다.
        val side = minOf(width - PIN_WIDTH.dp, height - (PIN_HEIGHT * 2).dp)
        if (me != null) {
            val (x, y) = spots.last()
            Column(Modifier.pin(width, height, side, x, y), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(PIN_ICON.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(BcColor.Background))
                    Box(Modifier.size(BcSpace.md.dp).clip(CircleShape).background(BcColor.Accent))
                }
                Text("내 위치", style = BcType.label12, color = BcColor.Text)
            }
        }
        stores.forEachIndexed { i, store ->
            val selected = store.id == selectedId
            val (x, y) = spots[i]
            Column(
                Modifier.pin(width, height, side, x, y).clickable(onClickLabel = "매장 고르기") { onSelect(store.id) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(PIN_ICON.dp).clip(CircleShape).background(if (selected) BcColor.Primary else BcColor.Background),
                    contentAlignment = Alignment.Center,
                ) { Icon(BcIcons.store, null, tint = if (selected) BcColor.OnPrimary else BcColor.Primary, modifier = Modifier.size(20.dp)) }
                Text(
                    store.name.removePrefix("코스트코 "), style = BcType.label12, color = if (selected) BcColor.Primary else BcColor.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text("약도 · 위쪽이 북쪽", style = BcType.caption11, color = BcColor.Sub, modifier = Modifier.align(Alignment.BottomEnd).padding(BcSpace.sm.dp))
    }
}

/** 표식 아이콘의 가운데가 그 좌표에 오게 놓는다. */
private fun Modifier.pin(width: Dp, height: Dp, side: Dp, x: Float, y: Float) = this
    .offset(x = width / 2 + side * (x - 0.5f) - (PIN_WIDTH / 2).dp, y = height / 2 + side * (y - 0.5f) - (PIN_ICON / 2).dp)
    .width(PIN_WIDTH.dp)
