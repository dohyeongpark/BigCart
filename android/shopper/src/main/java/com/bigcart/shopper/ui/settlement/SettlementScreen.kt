package com.bigcart.shopper.ui.settlement

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.ContentStateCard
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.ui.common.ShopperTopBar
import com.bigcart.shopper.ui.home.OrderCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 정산 내역: 내 주문 중 완료한 주문만 보여 준다. */
@HiltViewModel
class SettlementViewModel @Inject constructor(private val repo: ShopperRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<ShopperOrderSummaryDto>>>(UiState.Loading)
    val state = _state.asStateFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        _state.value = UiState.Loading
        repo.getMyOrders()
            .onSuccess { orders -> _state.value = UiState.Success(orders.filter { it.status == OrderStatus.COMPLETED }) }
            .onFailure { _state.value = UiState.Error(it.message ?: "정산 내역을 불러오지 못했어요.") }
    }
}

/** 마이 탭 [정산 내역]으로 여는 화면. */
@Composable
fun SettlementScreen(onBack: () -> Unit, onOrder: (Long) -> Unit, vm: SettlementViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    SettlementContent(state, onBack, onOrder, onRetry = { vm.load() })
}

/**
 * 정산 금액·지급일은 서버가 계산해 줘야 해서 아직 표시하지 않는다.
 * TODO(B-서버): 쇼퍼 정산 API(기간별 건수·금액·지급 상태)가 열리면 금액을 서버 값으로 표시. TODO(명세 9장)
 */
@Composable
fun SettlementContent(state: UiState<List<ShopperOrderSummaryDto>>, onBack: () -> Unit, onOrder: (Long) -> Unit, onRetry: () -> Unit) {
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
                item { NoticeCard("정산 금액은 준비 중이에요", "완료한 주문을 기준으로 서버에서 정산해 알려 드려요.", NoticeTone.Info) }
                item { SectionHeader("완료한 주문", trailing = "${state.data.size}건") }
                if (state.data.isEmpty()) {
                    item { ContentStateCard(BcIcons.receipt, "아직 완료한 주문이 없어요", "배달을 마친 주문이 여기에 보여요.") }
                }
                items(state.data, key = { it.id }) { OrderCard(it, onClick = { onOrder(it.id) }) }
            }
        }
    }
}

@Preview(showBackground = true, heightDp = 860)
@Composable
private fun SettlementPreview() = BigCartTheme {
    SettlementContent(
        UiState.Success(FakeShopperData.myOrders.map(FakeShopperData::summary).filter { it.status == OrderStatus.COMPLETED }), {}, {}, {},
    )
}
