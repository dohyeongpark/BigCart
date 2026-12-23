package com.bigcart.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bigcart.core.util.DeliveryStop
import com.bigcart.core.util.deliveryCaption
import com.bigcart.core.util.deliveryMarkers
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * 배송 중 배달 현황. 매장(왼쪽 끝)에서 내 문 앞(오른쪽 끝)까지의 막대 위에 쇼퍼와 고객을 프로필 사진으로 놓고,
 * 쇼퍼가 고객 쪽으로 다가오게 그린다. 소분 구매에서 나보다 먼저 받는 고객은 쇼퍼와 나 사이에 놓는다.
 * 어디에 놓을지(%)는 서버가 정한 값이다. 화면은 그 값을 그리고, 아이콘끼리 겹쳐서 가려지지 않게 벌리기만 한다.
 */

private val AvatarSize = 36.dp
private val RingWidth = 2.dp
private val BadgeSize = 16.dp
private val BadgeIconSize = 10.dp
private val BarHeight = 6.dp
private val StopDotSize = 10.dp

/** 아이콘 중심 사이의 최소 간격. 이만큼 떨어지면 포개져도 서로 절반 넘게 보인다. */
private val MinMarkerGap = 22.dp

/** 이보다 조금 움직였으면 다음 값이 올 때까지 천천히, 많이 움직였으면(오랜만에 화면을 열었을 때) 바로 옮긴다. */
private const val SMOOTH_STEP = 0.05f
private const val JUMP_MS = 1_200

private val DeliveryCardShape = RoundedCornerShape(BcRadius.card.dp)

/**
 * 배달 현황 카드. 쇼퍼(왼쪽)가 나(오른쪽 끝)에게 다가오는 막대와 안내 한 줄.
 *
 * @param shopperPercent 서버가 정한 쇼퍼 위치(매장 0, 내 문 앞 100)
 * @param estimated 쇼퍼의 실제 위치가 아니라 서버가 시간으로 추정한 위치면 true. 화면에 그렇게 밝힌다
 * @param stopsBeforeMe 나보다 먼저 받는 고객(배송 순서대로)
 * @param refreshMs 다음 값이 올 때까지의 간격. 그동안 쇼퍼가 멈춰 있지 않고 조금씩 움직이게 한다
 */
@Composable
fun DeliveryProgressCard(
    shopperPercent: Int,
    estimated: Boolean,
    shopperImagePath: String?,
    myImagePath: String?,
    modifier: Modifier = Modifier,
    stopsBeforeMe: List<DeliveryStop> = emptyList(),
    refreshMs: Int = 10_000,
) {
    Column(
        modifier.fillMaxWidth().clip(DeliveryCardShape).background(BcColor.Background).border(1.dp, BcColor.Line, DeliveryCardShape)
            .padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("배달 현황", style = BcType.title18, color = BcColor.Navy, modifier = Modifier.weight(1f))
            LocationSource(estimated)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val track = (maxWidth - AvatarSize).coerceAtLeast(1.dp)
            val trackPx = with(LocalDensity.current) { track.toPx() }
            val markers = remember(shopperPercent, stopsBeforeMe, track) { deliveryMarkers(shopperPercent, stopsBeforeMe, MinMarkerGap / track) }
            // 처음에는 그 자리에 바로 놓고, 값이 바뀌면 그쪽으로 움직인다.
            val progress = remember { Animatable(markers.progress) }
            LaunchedEffect(markers.progress) {
                val smooth = abs(markers.progress - progress.value) <= SMOOTH_STEP
                progress.animateTo(markers.progress, if (smooth) tween(refreshMs, easing = LinearEasing) else tween(JUMP_MS, easing = FastOutSlowInEasing))
            }
            fun at(fraction: Float) = IntOffset((trackPx * fraction).roundToInt(), 0)

            Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                // 오른쪽(나)부터 그려서 왼쪽 아이콘이 위에 온다. 포개져도 저마다 오른쪽 절반 넘게 보이고, 쇼퍼가 맨 위다.
                Box(Modifier.fillMaxWidth().height(AvatarSize)) {
                    DeliveryAvatar(
                        myImagePath, ring = BcColor.Navy, background = BcColor.InfoSurface, iconTint = BcColor.Primary,
                        description = "나", modifier = Modifier.offset { at(1f) },
                    )
                    stopsBeforeMe.indices.reversed().forEach { i ->
                        val stop = stopsBeforeMe[i]
                        DeliveryAvatar(
                            stop.imagePath, ring = BcColor.Background, background = BcColor.Surface, iconTint = BcColor.NeutralText,
                            description = "먼저 받는 고객 ${stop.name}" + if (stop.delivered) ", 배달 완료" else "",
                            modifier = Modifier.offset { at(markers.stops[i]) },
                            dimmed = stop.delivered, badge = BcIcons.check.takeIf { stop.delivered }, badgeColor = BcColor.Success,
                        )
                    }
                    DeliveryAvatar(
                        shopperImagePath, ring = BcColor.Primary, background = BcColor.Primary, iconTint = BcColor.OnPrimary,
                        description = "쇼퍼", modifier = Modifier.offset { at(markers.shopperAt(progress.value)) },
                        badge = BcIcons.truck, badgeColor = BcColor.Primary,
                    )
                }
                Canvas(
                    Modifier.fillMaxWidth().height(StopDotSize).semantics {
                        contentDescription = "쇼퍼가 온 거리"
                        progressBarRangeInfo = ProgressBarRangeInfo(shopperPercent.coerceIn(0, 100) / 100f, 0f..1f)
                    },
                ) {
                    val start = AvatarSize.toPx() / 2
                    val length = size.width - AvatarSize.toPx()
                    val y = size.height / 2
                    fun point(fraction: Float) = Offset(start + length * fraction, y)
                    drawLine(BcColor.PrimaryTrack, point(0f), point(1f), BarHeight.toPx(), StrokeCap.Round)
                    drawLine(BcColor.Primary, point(0f), point(progress.value), BarHeight.toPx(), StrokeCap.Round)
                    // 배송지마다 점을 찍는다. 쇼퍼가 지나간 곳은 채운다.
                    (markers.stops + 1f).forEach { stop ->
                        drawCircle(BcColor.Background, StopDotSize.toPx() / 2, point(stop))
                        drawCircle(if (stop <= progress.value) BcColor.Primary else BcColor.PrimaryTrack, StopDotSize.toPx() / 2 - RingWidth.toPx(), point(stop))
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    Text("매장 출발", style = BcType.caption11, color = BcColor.NeutralText, modifier = Modifier.weight(1f))
                    Text("내 문 앞", style = BcType.caption11, color = BcColor.NeutralText)
                }
            }
        }
        Text(deliveryCaption(stopsBeforeMe), style = BcType.body14Medium, color = BcColor.Text)
        if (estimated) {
            Text("쇼퍼 위치를 받지 못해 출발한 시각으로 어림한 위치예요.", style = BcType.caption12, color = BcColor.NeutralText)
        }
    }
}

/** 지금 보이는 위치가 쇼퍼 기기에서 온 것인지, 서버가 어림한 것인지. */
@Composable
private fun LocationSource(estimated: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
        if (!estimated) Box(Modifier.size(BcSpace.sm.dp).clip(CircleShape).background(BcColor.Success))
        Text(
            if (estimated) "예상 위치" else "실시간 위치",
            style = BcType.label12, color = if (estimated) BcColor.NeutralText else BcColor.SuccessText,
        )
    }
}

/** 테두리([ring])를 두른 프로필 사진. 사진이 없으면 사람 아이콘. [badge] 는 오른쪽 아래의 작은 표시. */
@Composable
private fun DeliveryAvatar(
    imagePath: String?,
    ring: Color,
    background: Color,
    iconTint: Color,
    description: String,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    badge: ImageVector? = null,
    badgeColor: Color = BcColor.Primary,
) {
    Box(modifier.size(AvatarSize).clearAndSetSemantics { contentDescription = description }) {
        Box(Modifier.matchParentSize().clip(CircleShape).background(ring).padding(RingWidth)) {
            ProfileAvatar(
                imagePath, Modifier.alpha(if (dimmed) 0.4f else 1f),
                size = (AvatarSize - RingWidth * 2).value.toInt(), background = background, iconTint = iconTint,
            )
        }
        if (badge != null) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(BadgeSize).clip(CircleShape).background(badgeColor).border(1.dp, BcColor.Background, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(badge, null, tint = BcColor.OnPrimary, modifier = Modifier.size(BadgeIconSize))
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360, name = "배달 현황 · 일반 주문(실시간 위치)")
@Composable
private fun DeliveryProgressPreview() = BigCartTheme {
    DeliveryProgressCard(45, estimated = false, shopperImagePath = null, myImagePath = null, modifier = Modifier.padding(BcSpace.lg.dp))
}

@Preview(showBackground = true, widthDp = 360, name = "배달 현황 · 위치를 못 받아 추정")
@Composable
private fun DeliveryProgressEstimatedPreview() = BigCartTheme {
    DeliveryProgressCard(20, estimated = true, shopperImagePath = null, myImagePath = null, modifier = Modifier.padding(BcSpace.lg.dp))
}

@Preview(showBackground = true, widthDp = 360, name = "배달 현황 · 소분 구매(먼저 받는 고객 둘, 한 곳 완료)")
@Composable
private fun DeliveryProgressSplitPreview() = BigCartTheme {
    DeliveryProgressCard(
        40, estimated = false, shopperImagePath = null, myImagePath = null, modifier = Modifier.padding(BcSpace.lg.dp),
        stopsBeforeMe = listOf(DeliveryStop("정○○", null, 25, delivered = true), DeliveryStop("장보기왕", null, 60, delivered = false)),
    )
}

@Preview(showBackground = true, widthDp = 360, name = "배달 현황 · 이웃끼리 소분 구매(위치가 거의 같음)")
@Composable
private fun DeliveryProgressNeighborsPreview() = BigCartTheme {
    DeliveryProgressCard(
        30, estimated = false, shopperImagePath = null, myImagePath = null, modifier = Modifier.padding(BcSpace.lg.dp),
        stopsBeforeMe = listOf(DeliveryStop("김○○", null, 93, delivered = false), DeliveryStop("라면좋아", null, 96, delivered = false)),
    )
}

@Preview(showBackground = true, widthDp = 360, name = "배달 현황 · 곧 도착")
@Composable
private fun DeliveryProgressArrivingPreview() = BigCartTheme {
    DeliveryProgressCard(
        99, estimated = false, shopperImagePath = null, myImagePath = null, modifier = Modifier.padding(BcSpace.lg.dp),
        stopsBeforeMe = listOf(DeliveryStop("정○○", null, 40, delivered = true)),
    )
}
