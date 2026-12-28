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
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSplitRoomDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.core.util.openDialer
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.navigation.GroupBuyRoute
import com.bigcart.customer.ui.auth.userMessage
import com.bigcart.customer.ui.order.OrderDetailBody
import com.bigcart.customer.ui.order.OrderDetailViewModel
import com.bigcart.customer.ui.order.isFinal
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

    /** 서버 알림에는 방 번호가 없어 주문 번호로도 찾는다. */
    private val orderId get() = (_state.value as? UiState.Success)?.data?.id

    init {
        viewModelScope.launch { FcmEventBus.events.filter { it.roomId == roomId || it.orderId == orderId }.collect { fetch() } }
    }

    fun load() = viewModelScope.launch { fetch() }

    private suspend fun fetch() {
        repo.splitOrder(roomId)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { if (_state.value !is UiState.Success) _state.value = UiState.Error(it.userMessage()) }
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
fun SplitOrderScreen(onBack: () -> Unit, onReview: (Route.ReviewEdit) -> Unit = {}, vm: SplitOrderViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { vm.refreshWhileVisible() }
    }
    SplitOrderContent(s, onBack, onRetry = { vm.load() }, onReview = onReview)
}

@Composable
fun SplitOrderContent(s: UiState<OrderDetailDto>, onBack: () -> Unit, onRetry: () -> Unit, onReview: (Route.ReviewEdit) -> Unit = {}) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("소분 구매 배달 과정", onBack)
        when (s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "배달 과정을 불러오지 못했어요", s.message, "다시 시도", onRetry)
            is UiState.Success -> {
                val o = s.data
                // 주문 취소 버튼은 없다. 소분 주문은 모집 중일 때 방 상세의 [참여 취소]로만 나간다(서버 규칙).
                OrderDetailBody(
                    o, error = null, modifier = Modifier.weight(1f), onReview = onReview, onDeliveryCompleted = null,
                    placedMessage = o.splitRoom.placedMessage(),
                )
                // 서버는 쇼퍼가 맡아 일하는 동안에만 전화번호를 준다. 번호가 없으면 버튼을 숨긴다.
                if (o.shopperPhone != null) BottomActionBar {
                    BcButton(
                        "쇼퍼에게 문의", { openDialer(context, o.shopperPhone) },
                        Modifier.fillMaxWidth(), type = BcButtonType.Secondary,
                    )
                }
            }
        }
    }
}

/** 접수 상태의 안내. 방이 차기 전에도 주문은 접수 상태라 모인 수량을 알려 준다. */
private fun OrderSplitRoomDto?.placedMessage(): String =
    if (this != null && status == SplitRoomStatus.OPEN) "${collectedCount}/${totalCount}개 모였어요. 모두 모이면 쇼퍼를 배정해요."
    else "수량이 모두 모였어요. 인증된 쇼퍼를 배정하고 있어요."

private val previewOrder = FakeGroupBuyData.order(FakeGroupBuyData.run { ramenRoom.withMine(9001, 8) }.copy(status = SplitRoomStatus.FULL), 5000, "2026-12-22T14:00:00")

@Preview(showBackground = true, heightDp = 800, name = "소분 구매 접수")
@Composable
private fun PlacedPreview() = BigCartTheme { SplitOrderContent(UiState.Success(previewOrder), {}, {}) }

/** 배송 중: 쇼퍼가 다른 배송지를 먼저 들르는 중이다. 다른 고객은 보이지 않고 남은 배송지 수만 한 줄로 나온다. */
internal val previewDeliveringSplitOrder = FakeGroupBuyData.advance(previewOrder, OrderStatus.DELIVERING).copy(delivery = FakeGroupBuyData.delivery)

@Preview(showBackground = true, heightDp = 800, name = "소분 구매 배달 중")
@Composable
private fun DeliveringPreview() = BigCartTheme { SplitOrderContent(UiState.Success(previewDeliveringSplitOrder), {}, {}) }

@Preview(showBackground = true, heightDp = 800, name = "불러오는 중")
@Composable
private fun LoadingPreview() = BigCartTheme { SplitOrderContent(UiState.Loading, {}, {}) }

@Preview(showBackground = true, heightDp = 800, name = "오류")
@Composable
private fun ErrorPreview() = BigCartTheme { SplitOrderContent(UiState.Error("아직 접수되지 않은 소분 구매예요."), {}, {}) }
