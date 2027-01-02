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
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.ui.common.MoreOrders
import com.bigcart.shopper.ui.common.ShopperTopBar
import com.bigcart.shopper.ui.common.appendPage
import com.bigcart.shopper.ui.common.completedDeliveries
import com.bigcart.shopper.ui.common.countLabel
import com.bigcart.shopper.ui.common.isFinished
import com.bigcart.shopper.ui.common.lastFinishedId
import com.bigcart.shopper.ui.common.moreAfterFirstPage
import com.bigcart.shopper.ui.common.moreOrdersItem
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
    private val _more = MutableStateFlow(MoreOrders.End)
    val more = _more.asStateFlow()

    /** 서버가 준 내 주문(소분 방을 한 줄로 합치기 전). 이어 받을 기준은 이 중 맨 뒤의 끝난 주문이다. */
    private var orders: List<ShopperOrderSummaryDto> = emptyList()

    init { load() }

    fun load() = viewModelScope.launch {
        _state.value = UiState.Loading
        repo.getMyOrders()
            .onSuccess { first ->
                orders = first
                _state.value = UiState.Success(first.completedDeliveries())
                _more.value = moreAfterFirstPage(first.count { it.isFinished })
            }
            .onFailure { _state.value = UiState.Error(it.message ?: "완료한 배달을 불러오지 못했어요.") }
    }

    /** 지금 받은 것 중 맨 뒤의 끝난 주문보다 오래된 끝난 주문 묶음을 이어 붙인다. */
    fun loadMore() {
        val last = orders.lastFinishedId() ?: return
        if (_more.value != MoreOrders.HasMore && _more.value != MoreOrders.Failed) return
        _more.value = MoreOrders.Loading
        viewModelScope.launch {
            repo.getMyOrdersBefore(last)
                .onSuccess { page ->
                    val (all, more) = orders.appendPage(page)
                    orders = all
                    _state.value = UiState.Success(all.completedDeliveries())
                    _more.value = more
                }
                .onFailure { _more.value = MoreOrders.Failed }
        }
    }
}

/** 마이 탭 [완료한 배달]으로 여는 화면. */
@Composable
fun CompletedDeliveriesScreen(onBack: () -> Unit, onOrder: (Long) -> Unit, vm: CompletedDeliveriesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val more by vm.more.collectAsStateWithLifecycle()
    CompletedDeliveriesContent(state, onBack, onOrder, onRetry = { vm.load() }, more = more, onLoadMore = { vm.loadMore() })
}

@Composable
fun CompletedDeliveriesContent(
    state: UiState<List<ShopperOrderSummaryDto>>,
    onBack: () -> Unit,
    onOrder: (Long) -> Unit,
    onRetry: () -> Unit,
    more: MoreOrders = MoreOrders.End,
    onLoadMore: () -> Unit = {},
) {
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
                item { SectionHeader("배달을 마친 주문", trailing = countLabel(state.data.size, more)) }
                if (state.data.isEmpty() && more == MoreOrders.End) {
                    item { ContentStateCard(BcIcons.truck, "아직 완료한 배달이 없어요", "배달을 마친 주문이 여기에 보여요.") }
                }
                items(state.data, key = { it.id }) { OrderCard(it, onClick = { onOrder(it.id) }, showStatus = it.status != OrderStatus.COMPLETED, showDate = true) }
                moreOrdersItem(more, onLoadMore)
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
