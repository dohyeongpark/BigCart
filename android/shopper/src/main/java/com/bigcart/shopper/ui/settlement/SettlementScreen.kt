package com.bigcart.shopper.ui.settlement

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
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
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.ContentStateCard
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.network.dto.ShopperSettlementDto
import com.bigcart.core.network.dto.ShopperSettlementItemDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.ui.common.ShopperTopBar
import com.bigcart.shopper.ui.common.formatDayTime
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 정산 내역: 서버가 계산한 배달비 정산을 보여 준다(SCRUM-122). */
@HiltViewModel
class SettlementViewModel @Inject constructor(private val repo: ShopperRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<ShopperSettlementDto>>(UiState.Loading)
    val state = _state.asStateFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        _state.value = UiState.Loading
        repo.getSettlement()
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { _state.value = UiState.Error(it.message ?: "정산 내역을 불러오지 못했어요.") }
    }
}

/** 마이 탭 [정산 내역]으로 여는 화면. */
@Composable
fun SettlementScreen(onBack: () -> Unit, onOrder: (Long) -> Unit, vm: SettlementViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    SettlementContent(state, onBack, onOrder, onRetry = { vm.load() })
}

/** 금액·건수·합계는 모두 서버 값이고 여기서 더하거나 곱하지 않는다. */
@Composable
fun SettlementContent(state: UiState<ShopperSettlementDto>, onBack: () -> Unit, onOrder: (Long) -> Unit, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        ShopperTopBar("정산 내역", onBack)
        when (state) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "정산 내역을 불러오지 못했어요", state.message, "다시 시도", onRetry)
            is UiState.Success -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(BcSpace.lg.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
            ) {
                item { TotalCard(state.data) }
                item { SectionHeader("배달별 정산", Modifier.padding(top = BcSpace.sm.dp), trailing = "${state.data.deliveryCount}건") }
                if (state.data.deliveries.isEmpty()) {
                    item { ContentStateCard(BcIcons.receipt, "아직 정산할 배달이 없어요", "배달을 마치면 배달비가 여기에 보여요.") }
                }
                items(state.data.deliveries, key = { it.orderId }) { SettlementRow(it, onClick = { onOrder(it.orderId) }) }
            }
        }
    }
}

@Composable
private fun TotalCard(settlement: ShopperSettlementDto) {
    NoticeCard("정산 금액 ${settlement.totalAmount.toWon()}", "완료한 배달 ${settlement.deliveryCount}건", NoticeTone.Info, large = true) {
        Text(
            "배달 한 건마다 배달비 ${settlement.amountPerDelivery.toWon()}을 정산해요. 소분 구매는 배송지 한 곳이 한 건이에요. 상품값과 대행 수수료는 포함하지 않아요.",
            style = BcType.caption12, color = BcColor.NeutralText,
        )
    }
}

@Composable
private fun SettlementRow(item: ShopperSettlementItemDto, onClick: () -> Unit) {
    BcCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                Text(item.splitRoomTitle?.let { "소분 구매 · $it" } ?: "주문 #${item.orderId}", style = BcType.body15Medium, color = BcColor.Navy)
                item.destination?.let { Text(it, style = BcType.caption12, color = BcColor.Text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                item.completedAt?.let { Text("${formatDayTime(it)} 완료", style = BcType.caption12, color = BcColor.Sub) }
            }
            Text(item.amount.toWon(), style = BcType.title18, color = BcColor.Navy)
        }
    }
}

@Preview(showBackground = true, heightDp = 860)
@Composable
private fun SettlementPreview() = BigCartTheme {
    SettlementContent(
        UiState.Success(FakeShopperData.settlement(FakeShopperData.myOrders)), {}, {}, {},
    )
}
