package com.bigcart.shopper.ui.settlement

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.ContentStateCard
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NotificationAction
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.BottomNavScaffold
import com.bigcart.core.designsystem.ShopperBottomNavigation
import com.bigcart.core.designsystem.ShopperTab
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.network.dto.SettlementPeriod
import com.bigcart.core.network.dto.ShopperSettlementDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.ui.common.ShopperTopBar
import com.bigcart.shopper.ui.common.formatDateRange
import com.bigcart.shopper.ui.common.formatKoreanTime
import com.bigcart.shopper.ui.home.ShopperBell
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 정산 내역: 고른 기간의 배달비 정산을 서버에서 받아 보여 준다(SCRUM-122). 처음에는 하루다. */
@HiltViewModel
class SettlementViewModel @Inject constructor(private val repo: ShopperRepository) : ViewModel() {
    private val _period = MutableStateFlow(SettlementPeriod.DAY)
    val period = _period.asStateFlow()

    private val _state = MutableStateFlow<UiState<ShopperSettlementDto>>(UiState.Loading)
    val state = _state.asStateFlow()

    /** 상단 종 버튼의 안 읽음 점. 못 받으면 이전 값을 둔다. */
    private val _hasUnread = MutableStateFlow(false)
    val hasUnread = _hasUnread.asStateFlow()

    private var loading: Job? = null

    init { load() }

    fun select(period: SettlementPeriod) {
        if (period == _period.value) return
        _period.value = period
        load()
    }

    /** 기간을 빠르게 바꿔도 앞 기간의 늦은 응답이 덮어쓰지 않게 이전 요청은 취소한다. */
    fun load() {
        loading?.cancel()
        _state.value = UiState.Loading
        loading = viewModelScope.launch {
            repo.getSettlement(_period.value)
                .onSuccess { _state.value = UiState.Success(it) }
                .onFailure { _state.value = UiState.Error(it.message ?: "정산 내역을 불러오지 못했어요.") }
        }
    }

    fun loadUnread() = viewModelScope.launch {
        repo.getNotifications().onSuccess { list -> _hasUnread.value = list.any { !it.read } }
    }
}

/** 마이 탭 [정산 내역]으로 여는 화면. */
@Composable
fun SettlementScreen(
    onBack: () -> Unit,
    onOrder: (Long) -> Unit,
    onNotifications: () -> Unit,
    onTab: (ShopperTab) -> Unit,
    vm: SettlementViewModel = hiltViewModel(),
) {
    val period by vm.period.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val hasUnread by vm.hasUnread.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.loadUnread() }
    SettlementContent(period, state, vm::select, onBack, onOrder, vm::load, ShopperBell(hasUnread, onNotifications), onTab)
}

/** 기간·금액·건수·묶음은 모두 서버 값이고 여기서 계산하지 않는다. */
@Composable
fun SettlementContent(
    period: SettlementPeriod,
    state: UiState<ShopperSettlementDto>,
    onPeriod: (SettlementPeriod) -> Unit = {},
    onBack: () -> Unit = {},
    onOrder: (Long) -> Unit = {},
    onRetry: () -> Unit = {},
    bell: ShopperBell = ShopperBell(),
    onTab: (ShopperTab) -> Unit = {},
) {
    BottomNavScaffold(bottomBar = { ShopperBottomNavigation(selected = ShopperTab.My, onSelect = onTab) }, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(BcColor.Background)) {
            ShopperTopBar("정산 내역", onBack, showMode = false) { NotificationAction(bell.onClick, bell.hasUnread) }
            PeriodButtons(period, onPeriod)
            Box(Modifier.weight(1f)) {
                when (state) {
                    UiState.Loading -> LoadingBox()
                    is UiState.Error -> ContentState(BcIcons.warning, "정산 내역을 불러오지 못했어요", state.message, "다시 시도", onRetry)
                    is UiState.Success -> SettlementList(state.data, onOrder)
                }
            }
        }
    }
}

private val SettlementPeriod.label get() = when (this) {
    SettlementPeriod.DAY -> "하루"
    SettlementPeriod.WEEK -> "1주일"
    SettlementPeriod.MONTH -> "한 달"
}

@Composable
private fun PeriodButtons(selected: SettlementPeriod, onSelect: (SettlementPeriod) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = BcSpace.lg.dp, end = BcSpace.lg.dp, top = BcSpace.md.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        SettlementPeriod.entries.forEach { period ->
            val active = period == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(BcRadius.thumbnail.dp))
                    .background(if (active) BcColor.Primary else BcColor.Surface)
                    .selectable(active, role = Role.Tab) { onSelect(period) }
                    .heightIn(min = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    period.label,
                    style = if (active) BcType.label14 else BcType.body14Regular,
                    color = if (active) BcColor.OnPrimary else BcColor.NeutralText,
                )
            }
        }
    }
}

@Composable
private fun SettlementList(data: ShopperSettlementDto, onOrder: (Long) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = BcSpace.lg.dp, top = BcSpace.md.dp, end = BcSpace.lg.dp, bottom = BcSpace.md.dp + com.bigcart.core.designsystem.LocalBottomNavInset.current),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        item { TotalCard(data) }
        item {
            SectionHeader(
                when (data.period) {
                    SettlementPeriod.DAY -> "주문별 내역"
                    SettlementPeriod.WEEK -> "날짜별 내역"
                    SettlementPeriod.MONTH -> "주간 내역"
                },
            )
        }
        if (data.deliveryCount == 0) {
            item { ContentStateCard(BcIcons.receipt, "완료한 배달이 없어요", "배달을 마치면 배달비가 여기에 보여요.") }
        }
        items(data.deliveries, key = { "order-${it.orderId}" }) {
            AmountRow(it.storeName, "주문 #${it.orderId} · ${formatKoreanTime(it.completedAt)}", it.amount, Modifier.clickable { onOrder(it.orderId) })
        }
        items(data.groups, key = { "group-${it.startDate}" }) {
            AmountRow(formatDateRange(it.startDate, it.endDate), "배달 완료 ${it.deliveryCount}건", it.amount)
        }
    }
}

@Composable
private fun TotalCard(data: ShopperSettlementDto) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.InfoSurface).padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        Text(formatDateRange(data.startDate, data.endDate, withYear = true), style = BcType.caption12, color = BcColor.NeutralText)
        Text(
            when (data.period) {
                SettlementPeriod.DAY -> "오늘 번 금액"
                SettlementPeriod.WEEK -> "이번 주에 번 금액"
                SettlementPeriod.MONTH -> "이번 달에 번 금액"
            },
            style = BcType.label14, color = BcColor.Navy,
        )
        Text(data.totalAmount.toWon(), style = BcType.amount28, color = BcColor.Primary)
        Text("배달 완료 ${data.deliveryCount}건", style = BcType.caption12, color = BcColor.NeutralText)
    }
}

@Composable
private fun AmountRow(title: String, body: String, amount: Int, modifier: Modifier = Modifier) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(BcColor.Surface).then(modifier).padding(BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = BcType.label14, color = BcColor.Text)
            Text(body, style = BcType.caption12, color = BcColor.NeutralText)
        }
        Text(amount.toWon(), style = BcType.price, color = BcColor.Navy)
    }
}

@Composable
private fun PreviewOf(period: SettlementPeriod) = BigCartTheme {
    SettlementContent(period, UiState.Success(FakeShopperData.sampleSettlement(period)))
}

@Preview(showBackground = true, heightDp = 800, name = "하루")
@Composable
private fun DailyPreview() = PreviewOf(SettlementPeriod.DAY)

@Preview(showBackground = true, heightDp = 800, name = "1주일")
@Composable
private fun WeeklyPreview() = PreviewOf(SettlementPeriod.WEEK)

@Preview(showBackground = true, heightDp = 800, name = "한 달")
@Composable
private fun MonthlyPreview() = PreviewOf(SettlementPeriod.MONTH)
