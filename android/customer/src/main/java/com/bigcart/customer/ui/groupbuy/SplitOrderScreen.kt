package com.bigcart.customer.ui.groupbuy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.util.openDialer
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.navigation.GroupBuyRoute
import com.bigcart.customer.ui.order.OrderDetailBody
import com.bigcart.customer.ui.order.OrderDetailViewModel
import com.bigcart.customer.ui.order.isFinal
import com.bigcart.customer.ui.order.placedMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 접수된 소분 구매에서 내 몫의 주문. 갱신 방식은 일반 주문 상세와 같다(FCM + 보이는 동안 10초마다). */
@HiltViewModel
class SplitOrderViewModel(private val roomId: Long, private val repo: GroupBuyRepository) : ViewModel() {
    @Inject constructor(savedStateHandle: SavedStateHandle, repo: GroupBuyRepository) :
        this(savedStateHandle.toRoute<GroupBuyRoute.SplitOrder>().roomId, repo)

    private val _state = MutableStateFlow<UiState<OrderDetailDto>>(UiState.Loading)
    val state = _state.asStateFlow()

    init {
        // 서버 푸시에는 아직 roomId 가 없어 내 주문 번호로도 맞춰 본다.
        viewModelScope.launch {
            FcmEventBus.events.filter { it.roomId == roomId || (it.orderId != null && it.orderId == (_state.value as? UiState.Success)?.data?.id) }.collect { fetch() }
        }
    }

    fun load() = viewModelScope.launch { fetch() }

    private suspend fun fetch() {
        repo.splitOrder(roomId)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { if (_state.value !is UiState.Success) _state.value = UiState.Error(it.message ?: "잠시 후 다시 시도해 주세요.") }
    }

    /** 화면이 보이는 동안 재조회한다. 배달 완료·취소면 끝난다. */
    suspend fun refreshWhileVisible() {
        while (true) {
            fetch()
            if ((_state.value as? UiState.Success)?.data?.status?.isFinal == true) return
            delay(OrderDetailViewModel.POLL_INTERVAL_MS)
        }
    }
}

/** 소분 구매 배달 과정. 일반 주문 상세와 같은 진행 바·품목·금액을 쓴다. */
@Composable
fun SplitOrderScreen(onBack: () -> Unit, vm: SplitOrderViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { vm.refreshWhileVisible() }
    }
    SplitOrderContent(s, onBack, onRetry = { vm.load() })
}

@Composable
fun SplitOrderContent(s: UiState<OrderDetailDto>, onBack: () -> Unit, onRetry: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("소분 구매 배달 과정", onBack)
        when (s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "배달 과정을 불러오지 못했어요", s.message, "다시 시도", onRetry)
            is UiState.Success -> {
                val o = s.data
                // 접수된 소분 주문은 한 명만 취소할 수 없다. TODO: 소분 상품의 상품평이 정해지면 버튼을 연다.
                OrderDetailBody(
                    o, error = null, modifier = Modifier.weight(1f), onReview = {}, onDeliveryCompleted = null,
                    placedMessage = o.splitRoom?.placedMessage() ?: "수량이 모두 모였어요. 인증된 쇼퍼를 배정하고 있어요.",
                )
                if (o.status != OrderStatus.PLACED && !o.status.isFinal) BottomActionBar {
                    BcButton(
                        "쇼퍼에게 문의", { openDialer(context, o.shopperPhone) },
                        Modifier.fillMaxWidth(), type = BcButtonType.Secondary, enabled = o.shopperPhone != null,
                    )
                }
            }
        }
    }
}

private val previewOrder = FakeGroupBuyData.order(FakeGroupBuyData.withMine(FakeGroupBuyData.ramenRoom, mapOf(FakeGroupBuyData.ramen.id to 8)), 5000, "2026-12-22T14:00:00")

@Preview(showBackground = true, heightDp = 800, name = "소분 구매 접수")
@Composable
private fun PlacedPreview() = BigCartTheme { SplitOrderContent(UiState.Success(previewOrder), {}, {}) }

@Preview(showBackground = true, heightDp = 800, name = "소분 구매 배달 중")
@Composable
private fun DeliveringPreview() = BigCartTheme { SplitOrderContent(UiState.Success(FakeGroupBuyData.advance(previewOrder, OrderStatus.DELIVERING)), {}, {}) }

@Preview(showBackground = true, heightDp = 800, name = "불러오는 중")
@Composable
private fun LoadingPreview() = BigCartTheme { SplitOrderContent(UiState.Loading, {}, {}) }

@Preview(showBackground = true, heightDp = 800, name = "오류")
@Composable
private fun ErrorPreview() = BigCartTheme { SplitOrderContent(UiState.Error("아직 접수되지 않은 소분 구매예요."), {}, {}) }
