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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.bigcart.core.designsystem.IconBox
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.ui.auth.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NotificationViewModel @Inject constructor(private val members: MemberRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<NotificationDto>>>(UiState.Loading)
    val state = _state.asStateFlow()

    private val errors = Channel<String>(Channel.BUFFERED)

    /** 삭제에 실패했을 때 보여 줄 문구. */
    val deleteErrors = errors.receiveAsFlow()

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

    /**
     * 알림 하나를 지운다(SCRUM-20). 목록에서 먼저 빼고 서버에 요청한다.
     * 이미 지워진 알림(NOT_FOUND)은 지운 것으로 보고, 그 밖의 실패면 제자리에 되돌리고 알린다.
     */
    fun delete(id: Long) {
        val list = (_state.value as? UiState.Success)?.data ?: return
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return
        val removed = list[index]
        _state.value = UiState.Success(list - removed)
        viewModelScope.launch {
            members.deleteNotification(id).onFailure { e ->
                if ((e as? ApiException)?.code == ApiErrorCode.NOT_FOUND) return@onFailure
                val now = (_state.value as? UiState.Success)?.data ?: return@onFailure
                if (now.none { it.id == id }) {
                    _state.value = UiState.Success(now.toMutableList().apply { add(index.coerceAtMost(size), removed) })
                }
                errors.send("알림을 지우지 못했어요. ${e.userMessage()}")
            }
        }
    }
}

/** 알림함. 주문 관련 알림을 누르면 주문 상세로 간다. */
@Composable
fun NotificationScreen(onBack: () -> Unit, onOrder: (Long) -> Unit, vm: NotificationViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(vm) { vm.deleteErrors.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        DetailTopAppBar("알림함", onBack)
        when (val d = s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "알림을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
            is UiState.Success -> if (d.data.isEmpty()) {
                ContentState(BcIcons.notifications, "새 알림이 없어요", "주문 상태가 바뀌면 알려 드릴게요")
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(d.data, key = { it.id }) { n -> NotificationCard(n, onClick = { n.orderId?.let(onOrder) }, onDelete = { vm.delete(n.id) }) }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(n: NotificationDto, onClick: () -> Unit, onDelete: () -> Unit) {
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
            IconBox(BcIcons.close, "알림 삭제", onDelete, tint = BcColor.Neutral)
        }
    }
}

/** "2026-12-12T17:12:00" → "12.12 17:12" (서버 형식 확정 전 단순 표시). */
private fun timeLabel(iso: String): String = runCatching {
    val (date, time) = iso.split("T")
    val (_, m, d) = date.split("-")
    "$m.$d ${time.take(5)}"
}.getOrDefault(iso)
