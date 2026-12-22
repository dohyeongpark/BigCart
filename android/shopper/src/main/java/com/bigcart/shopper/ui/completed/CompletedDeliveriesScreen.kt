package com.bigcart.shopper.ui.completed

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
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.ui.common.ShopperTopBar
import com.bigcart.shopper.ui.common.completedDeliveries
import com.bigcart.shopper.ui.home.OrderCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 완료한 배달: 내 주문 중 서버가 완료로 준 것만 보여 준다. 소분 방은 한 줄이다. */
@HiltViewModel
class CompletedDeliveriesViewModel @Inject constructor(private val repo: ShopperRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<ShopperOrderSummaryDto>>>(UiState.Loading)
    val state = _state.asStateFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        _state.value = UiState.Loading
        repo.getMyOrders()
            .onSuccess { orders -> _state.value = UiState.Success(orders.completedDeliveries()) }
            .onFailure { _state.value = UiState.Error(it.message ?: "완료한 배달을 불러오지 못했어요.") }
    }
}

/** 마이 탭 [완료한 배달]으로 여는 화면. */
@Composable
fun CompletedDeliveriesScreen(onBack: () -> Unit, onOrder: (Long) -> Unit, vm: CompletedDeliveriesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    CompletedDeliveriesContent(state, onBack, onOrder, onRetry = { vm.load() })
}

@Composable
fun CompletedDeliveriesContent(state: UiState<List<ShopperOrderSummaryDto>>, onBack: () -> Unit, onOrder: (Long) -> Unit, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        ShopperTopBar("완료한 배달", onBack)
        when (state) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "완료한 배달을 불러오지 못했어요", state.message, "다시 시도", onRetry)
            is UiState.Success -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(BcSpace.lg.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
            ) {
                item { SectionHeader("배달을 마친 주문", trailing = "${state.data.size}건") }
                if (state.data.isEmpty()) {
                    item { ContentStateCard(BcIcons.truck, "아직 완료한 배달이 없어요", "배달을 마친 주문이 여기에 보여요.") }
                }
                items(state.data, key = { it.id }) { OrderCard(it, onClick = { onOrder(it.id) }, showDate = true) }
            }
        }
    }
}

@Preview(showBackground = true, heightDp = 860)
@Composable
private fun CompletedDeliveriesPreview() = BigCartTheme {
    CompletedDeliveriesContent(
        UiState.Success(FakeShopperData.myOrders.map(FakeShopperData::summary).completedDeliveries()), {}, {}, {},
    )
}
