package com.bigcart.customer.ui.notification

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.customer.data.repository.MemberRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NotificationViewModel @Inject constructor(private val members: MemberRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<NotificationDto>>>(UiState.Loading)
    val state = _state.asStateFlow()

    init {
        load()
        // 알림함을 보고 있을 때 온 알림도 바로 보이게 한다.
        viewModelScope.launch { FcmEventBus.events.collect { load() } }
    }

    fun load() = viewModelScope.launch {
        if (_state.value !is UiState.Success) _state.value = UiState.Loading // 보던 목록은 새 목록이 올 때까지 둔다
        members.getNotifications()
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { _state.value = UiState.Error(it.message ?: "알림을 불러오지 못했어요.") }
    }
}

/** 알림함. 주문 관련 알림을 누르면 주문 상세로 간다. */
@Composable
fun NotificationScreen(onBack: () -> Unit, onOrder: (Long) -> Unit, vm: NotificationViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        DetailTopAppBar("알림함", onBack)
        when (val d = s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "알림을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
            is UiState.Success -> if (d.data.isEmpty()) {
                ContentState(BcIcons.notifications, "새 알림이 없어요", "주문 상태가 바뀌면 알려 드릴게요")
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(d.data, key = { it.id }) { n -> NotificationCard(n, onClick = { n.orderId?.let(onOrder) }) }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(n: NotificationDto, onClick: () -> Unit) {
    BcCard(Modifier.fillMaxWidth().clickable(enabled = n.orderId != null, onClick = onClick), background = if (n.read) BcColor.Background else BcColor.InfoSurface) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).background(BcColor.Background, CircleShape), contentAlignment = Alignment.Center) {
                Text(if (n.type == "ITEM_STATUS_CHANGED") "📦" else "🛒")
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n.title, style = BcType.body15Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
                    Text(timeLabel(n.createdAt), style = BcType.caption11, color = BcColor.Neutral)
                }
                Text(n.body, style = BcType.body14Regular, color = BcColor.Sub)
            }
            if (!n.read) Box(Modifier.size(7.dp).background(BcColor.Accent, CircleShape))
        }
    }
}

/** "2026-12-12T17:12:00" → "12.12 17:12" (서버 형식 확정 전 단순 표시). */
private fun timeLabel(iso: String): String = runCatching {
    val (date, time) = iso.split("T")
    val (_, m, d) = date.split("-")
    "$m.$d ${time.take(5)}"
}.getOrDefault(iso)
