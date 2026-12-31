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
import com.bigcart.core.util.deliveryCaption
import com.bigcart.core.util.shopperMarkerAt
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * 배송 중 배달 현황. 매장(왼쪽 끝)에서 내 문 앞(오른쪽 끝)까지의 막대 위에 쇼퍼와 나를 프로필 사진으로 놓고,
 * 쇼퍼가 내 쪽으로 다가오게 그린다. 소분 구매에서 쇼퍼가 다른 배송지를 먼저 들러도 다른 고객은 그리지 않고,
 * 남은 배송지 수만 한 줄로 알린다. 쇼퍼의 위치(%)와 남은 배송지 수는 서버가 정한 값이고 화면은 그리기만 한다.
 */

private val AvatarSize = 36.dp
private val RingWidth = 2.dp
private val BadgeSize = 16.dp
/** 16dp 배지 안의 트럭 그림. 12dp 로 키우면 테두리에 닿아서 10dp 로 둔다. */
private val BadgeIconSize = 10.dp
private val BarHeight = 8.dp
private val EndDotSize = 12.dp

/** 쇼퍼와 내 아이콘 중심 사이의 최소 간격. 이만큼 떨어지면 포개져도 내 아이콘이 절반 넘게 보인다. */
private val MinMarkerGap = 24.dp

/** 이보다 조금 움직였으면 다음 값이 올 때까지 천천히, 많이 움직였으면(오랜만에 화면을 열었을 때) 바로 옮긴다. */
private const val SMOOTH_STEP = 0.05f
private const val JUMP_MS = 1_200

private val DeliveryCardShape = RoundedCornerShape(BcRadius.card.dp)

/**
 * 배달 현황 카드. 쇼퍼(왼쪽)가 나(오른쪽 끝)에게 다가오는 막대와 안내 한 줄.
 *
 * @param shopperPercent 서버가 정한 쇼퍼 위치(매장 0, 내 문 앞 100)
 * @param estimated 쇼퍼의 실제 위치가 아니라 서버가 시간으로 추정한 위치면 true. 화면에 그렇게 밝힌다
 * @param remainingStops 쇼퍼가 나보다 먼저 들를 남은 배송지 수(소분 구매). 서버가 준 값이다
 * @param refreshMs 다음 값이 올 때까지의 간격. 그동안 쇼퍼가 멈춰 있지 않고 조금씩 움직이게 한다
 */
@Composable
fun DeliveryProgressCard(
    shopperPercent: Int,
    estimated: Boolean,
    shopperImagePath: String?,
    myImagePath: String?,
    modifier: Modifier = Modifier,
    remainingStops: Int = 0,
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
            val target = shopperPercent.coerceIn(0, 100) / 100f
            // 처음에는 그 자리에 바로 놓고, 값이 바뀌면 그쪽으로 움직인다.
            val progress = remember { Animatable(target) }
            LaunchedEffect(target) {
                val smooth = abs(target - progress.value) <= SMOOTH_STEP
                progress.animateTo(target, if (smooth) tween(refreshMs, easing = LinearEasing) else tween(JUMP_MS, easing = FastOutSlowInEasing))
            }
            fun at(fraction: Float) = IntOffset((trackPx * fraction).roundToInt(), 0)

            Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                // 나를 먼저 그려서 쇼퍼가 위에 온다. 다 와서 포개져도 내 아이콘은 절반 넘게 보인다.
                Box(Modifier.fillMaxWidth().height(AvatarSize)) {
                    DeliveryAvatar(
                        myImagePath, ring = BcColor.Navy, background = BcColor.InfoSurface, iconTint = BcColor.Primary,
                        description = "나", modifier = Modifier.offset { at(1f) },
                    )
                    DeliveryAvatar(
                        shopperImagePath, ring = BcColor.Primary, background = BcColor.Primary, iconTint = BcColor.OnPrimary,
                        description = "쇼퍼", modifier = Modifier.offset { at(shopperMarkerAt(progress.value, MinMarkerGap / track)) },
                        badge = BcIcons.truck,
                    )
                }
                Canvas(
                    Modifier.fillMaxWidth().height(EndDotSize).semantics {
                        contentDescription = "쇼퍼가 온 거리"
                        progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f)
                    },
                ) {
                    val start = AvatarSize.toPx() / 2
                    val length = size.width - AvatarSize.toPx()
                    val y = size.height / 2
                    fun point(fraction: Float) = Offset(start + length * fraction, y)
                    drawLine(BcColor.PrimaryTrack, point(0f), point(1f), BarHeight.toPx(), StrokeCap.Round)
                    drawLine(BcColor.Primary, point(0f), point(progress.value), BarHeight.toPx(), StrokeCap.Round)
                    // 내 문 앞에 점을 찍는다. 쇼퍼가 닿으면 채운다.
                    drawCircle(BcColor.Background, EndDotSize.toPx() / 2, point(1f))
                    drawCircle(if (progress.value >= 1f) BcColor.Primary else BcColor.PrimaryTrack, EndDotSize.toPx() / 2 - RingWidth.toPx(), point(1f))
                }
                Row(Modifier.fillMaxWidth()) {
                    Text("매장 출발", style = BcType.caption11, color = BcColor.NeutralText, modifier = Modifier.weight(1f))
                    Text("내 문 앞", style = BcType.caption11, color = BcColor.NeutralText)
                }
            }
        }
        Text(deliveryCaption(remainingStops), style = BcType.body14Medium, color = BcColor.Text)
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
    badge: ImageVector? = null,
) {
    Box(modifier.size(AvatarSize).clearAndSetSemantics { contentDescription = description }) {
        Box(Modifier.matchParentSize().clip(CircleShape).background(ring).padding(RingWidth)) {
            ProfileAvatar(imagePath, size = (AvatarSize - RingWidth * 2).value.toInt(), background = background, iconTint = iconTint)
        }
        if (badge != null) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(BadgeSize).clip(CircleShape).background(BcColor.Primary).border(1.dp, BcColor.Background, CircleShape),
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

@Preview(showBackground = true, widthDp = 360, name = "배달 현황 · 소분 구매(다른 배송지를 먼저 들름)")
@Composable
private fun DeliveryProgressSplitPreview() = BigCartTheme {
    DeliveryProgressCard(
        40, estimated = false, shopperImagePath = null, myImagePath = null, modifier = Modifier.padding(BcSpace.lg.dp),
        remainingStops = 2,
    )
}

@Preview(showBackground = true, widthDp = 360, name = "배달 현황 · 곧 도착")
@Composable
private fun DeliveryProgressArrivingPreview() = BigCartTheme {
    DeliveryProgressCard(99, estimated = false, shopperImagePath = null, myImagePath = null, modifier = Modifier.padding(BcSpace.lg.dp))
}
