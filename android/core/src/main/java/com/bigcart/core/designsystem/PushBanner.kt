package com.bigcart.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** 배너가 떠 있는 시간. */
private const val BANNER_MS = 5_000L

private val BannerShape = RoundedCornerShape(BcRadius.card.dp)

/**
 * 앱을 보고 있을 때 온 알림 배너. 위에서 내려와 5초 뒤 사라지고, 위로 밀면 바로 닫힌다.
 * [id] 가 바뀌면 새 알림으로 보고 시간을 다시 센다.
 */
@Composable
fun PushBannerHost(id: Any, title: String, body: String?, onClick: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) = key(id) {
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val dismissed by rememberUpdatedState(onDismiss)
    LaunchedEffect(Unit) {
        delay(BANNER_MS)
        visible.targetState = false
    }
    LaunchedEffect(visible.isIdle, visible.currentState) {
        if (visible.isIdle && !visible.currentState && !visible.targetState) dismissed()
    }
    AnimatedVisibility(
        visibleState = visible,
        modifier = modifier,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
    ) {
        PushBanner(
            title, body, onClick,
            Modifier.statusBarsPadding().padding(BcSpace.md.dp).pointerInput(Unit) {
                detectVerticalDragGestures { _, dy -> if (dy < 0) visible.targetState = false }
            },
        )
    }
}

@Composable
fun PushBanner(title: String, body: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .shadow(BcSpace.md.dp, BannerShape)
            .clip(BannerShape)
            .background(BcColor.Background)
            .border(1.dp, BcColor.Line, BannerShape)
            .clickable(onClick = onClick)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Box(Modifier.clip(CircleShape).background(BcColor.InfoSurface).padding(BcSpace.sm.dp)) {
            Icon(BcIcons.notifications, null, tint = BcColor.Primary, modifier = Modifier.size(BcSpace.lg.dp + BcSpace.xs.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = BcType.label14, color = BcColor.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!body.isNullOrBlank()) {
                Text(body, style = BcType.caption12, color = BcColor.Sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PushBannerPreview() = BigCartTheme {
    PushBanner("배송을 시작했어요", "쇼퍼가 코스트코 대구점에서 출발했어요.", {}, Modifier.padding(BcSpace.md.dp))
}
