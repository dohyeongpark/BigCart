package com.bigcart.customer.ui.notification

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.customer.data.repository.MemberRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NotificationViewModel @Inject constructor(private val members: MemberRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<NotificationDto>>>(UiState.Loading)
    val state = _state.asStateFlow()
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    init {
        load()
        // 알림함을 보고 있을 때 온 알림도 바로 보이게 한다.
        viewModelScope.launch { FcmEventBus.events.collect { load() } }
    }

    fun load() = viewModelScope.launch {
        if (_state.value !is UiState.Success) _state.value = UiState.Loading // 보던 목록은 새 목록이 올 때까지 둔다
        members.getNotifications()
            .onSuccess {
                // 목록은 서버가 준 read 값 그대로 먼저 보여 준 뒤 읽음 처리한다. 실패해도 다음에 열 때 다시 보낸다.
                _state.value = UiState.Success(it)
                members.markAllNotificationsRead()
            }
            .onFailure { _state.value = UiState.Error(it.message ?: "알림을 불러오지 못했어요.") }
    }

    fun delete(id: Long) = viewModelScope.launch {
        members.deleteNotification(id)
            .onSuccess { remove(id) }
            .onFailure {
                // NOT_FOUND 는 다른 곳에서 이미 지운 알림이라 지운 것과 같다.
                if ((it as? ApiException)?.code == ApiErrorCode.NOT_FOUND) remove(id)
                else messages.tryEmit(it.message ?: "알림을 지우지 못했어요.")
            }
    }

    // 응답을 기다리는 동안 load() 가 목록을 바꿀 수 있어 그 시점의 목록에서 뺀다.
    private fun remove(id: Long) = _state.update { s ->
        if (s is UiState.Success) UiState.Success(s.data.filterNot { it.id == id }) else s
    }
}

/** 알림이 없을 때 고객에게 보이는 안내. */
const val CUSTOMER_EMPTY_MESSAGE = "주문 상태가 바뀌면 알려 드릴게요"

/** 알림함. 주문 관련 알림을 누르면 주문 상세로 간다. */
@Composable
fun NotificationScreen(
    onBack: () -> Unit,
    onOrder: (Long) -> Unit,
    vm: NotificationViewModel = hiltViewModel(),
    /** 소분 구매 알림 → 그 방의 배달 과정. */
    onSplitOrder: (Long) -> Unit = {},
    emptyMessage: String = CUSTOMER_EMPTY_MESSAGE,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        DetailTopAppBar("알림함", onBack)
        when (val d = s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "알림을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
            is UiState.Success -> if (d.data.isEmpty()) {
                ContentState(BcIcons.notifications, "새 알림이 없어요", emptyMessage)
            } else {
                LazyColumn(contentPadding = PaddingValues(BcSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                    items(d.data, key = { it.id }) { n ->
                        NotificationCard(n, onClick = { n.roomId?.let(onSplitOrder) ?: n.orderId?.let(onOrder) }, onDelete = { vm.delete(n.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(n: NotificationDto, onClick: () -> Unit, onDelete: () -> Unit) {
    BcCard(Modifier.fillMaxWidth().clickable(enabled = n.orderId != null || n.roomId != null, onClick = onClick), background = if (n.read) BcColor.Background else BcColor.InfoSurface) {
        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            val look = notificationLook(n)
            Box(Modifier.size(36.dp).background(look.background, CircleShape), contentAlignment = Alignment.Center) {
                Icon(look.icon, null, tint = look.tint, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n.title, style = BcType.body15Medium, color = BcColor.Text, modifier = Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(timeLabel(n.createdAt), style = BcType.caption11, color = BcColor.Neutral)
                }
                Text(n.body, style = BcType.body14Regular, color = BcColor.Sub)
            }
            // 읽은 알림도 점 자리를 비워 둬 삭제 버튼 위치가 카드마다 같게 한다.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(BcSpace.sm.dp).background(if (n.read) Color.Transparent else BcColor.Accent, CircleShape))
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onDelete, onClickLabel = "알림 삭제"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(BcIcons.close, "알림 삭제", tint = BcColor.Sub, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** "2026-12-12T17:12:00" → "12.12 17:12" (서버 형식 확정 전 단순 표시). */
private fun timeLabel(iso: String): String = runCatching {
    val (date, time) = iso.split("T")
    val (_, m, d) = date.split("-")
    "$m.$d ${time.take(5)}"
}.getOrDefault(iso)
