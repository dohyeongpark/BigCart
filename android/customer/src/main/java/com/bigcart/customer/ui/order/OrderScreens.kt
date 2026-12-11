package com.bigcart.customer.ui.order

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bigcart.core.designsystem.AmountLine
import com.bigcart.core.designsystem.BadgeState
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.ItemRow
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.OrderStepper
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.StatusBadge
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.model.ReceiveType
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.util.NameMasker
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.ui.common.badge
import com.bigcart.customer.ui.common.headline
import com.bigcart.customer.ui.common.stepperLabels
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import javax.inject.Inject

// ---------------- 주문내역 (탭) ----------------

@HiltViewModel
class OrderListViewModel @Inject constructor(private val repo: OrderRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<OrderSummaryDto>>>(UiState.Loading)
    val state = _state.asStateFlow()

    fun load() = viewModelScope.launch {
        repo.getMyOrders()
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { _state.value = UiState.Error(it.message ?: "주문내역을 불러오지 못했어요.") }
    }
}

@Composable
fun OrderListScreen(onOrder: (Long) -> Unit, vm: OrderListViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load() }
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        DetailTopAppBar("주문내역", onBack = null)
        when (val d = s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState("😥", "주문내역을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
            is UiState.Success -> if (d.data.isEmpty()) {
                ContentState("🧾", "아직 주문한 내역이 없어요", "AI 장보기로 1분 만에 주문해 보세요")
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(d.data, key = { it.id }) { o ->
                        Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable { onOrder(o.id) }) {
                            BcCard {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("주문번호 ${o.id}", style = BcType.caption12, color = BcColor.Sub, modifier = Modifier.weight(1f))
                                        Text(
                                            o.status.label, style = BcType.label12,
                                            color = if (o.status == OrderStatus.CANCELED) BcColor.ErrorText else BcColor.Primary,
                                        )
                                    }
                                    Text("${o.storeName} · 상품 ${o.itemCount}개", style = BcType.body15Medium, color = BcColor.Text)
                                    Text(o.totalAmount.toWon(), style = BcType.price, color = BcColor.Text)
                                    // TODO(F22): 재주문 버튼
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------- 주문 상세 (기획서 ③ 실시간 주문 현황) ----------------

@HiltViewModel
class OrderDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: OrderRepository,
) : ViewModel() {
    val orderId = savedStateHandle.toRoute<Route.OrderDetail>().orderId
    private val _state = MutableStateFlow<UiState<OrderDetailDto>>(UiState.Loading)
    val state = _state.asStateFlow()
    val error = MutableStateFlow<String?>(null)

    init {
        // 화면 갱신은 FCM 으로만: 이 주문의 이벤트가 오면 재조회한다.
        viewModelScope.launch { FcmEventBus.events.filter { it.orderId == orderId }.collect { load() } }
    }

    fun load() = viewModelScope.launch {
        repo.getOrder(orderId)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { if (_state.value !is UiState.Success) _state.value = UiState.Error(it.message ?: "주문을 불러오지 못했어요.") }
    }

    fun cancel() = viewModelScope.launch {
        repo.cancelOrder(orderId)
            .onSuccess { load() }
            .onFailure { e -> error.value = (e as? ApiException)?.code?.message ?: "취소하지 못했어요." }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderDetailScreen(onBack: () -> Unit, vm: OrderDetailViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load() } // 재진입 시 재조회
    val context = LocalContext.current
    var deliverySheet by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("주문 상세", onBack)
        when (val d = s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState("😥", "주문을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
            is UiState.Success -> {
                val o = d.data
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    StatusHero(o)
                    Spacer(Modifier.height(20.dp))
                    val picked = o.items.count { it.status == ItemStatus.PICKED }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("품목 진행 현황", style = BcType.body15Medium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = BcColor.Text, modifier = Modifier.weight(1f))
                        Text("$picked / ${o.items.size} 담음", style = BcType.caption12, color = BcColor.Sub)
                    }
                    o.items.forEachIndexed { i, item ->
                        if (i > 0) HorizontalDivider(color = BcColor.Line)
                        ItemRow(
                            name = item.name,
                            detail = "${item.quantity}개 · ${item.price.toWon()}",
                            emoji = ProductVisual.emoji(item.name, ""),
                            thumbBackground = ProductVisual.background(item.productId),
                            badge = item.status.badge(o.status),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(BcColor.Surface).padding(14.dp)) {
                        AmountLine("상품 금액", o.itemsAmount.toWon())
                        if (o.serviceFee > 0) AmountLine("대행 수수료", o.serviceFee.toWon())
                        if (o.deliveryFee > 0) AmountLine("배송비", o.deliveryFee.toWon())
                        if (o.refundAmount > 0) {
                            AmountLine("품절 환불", "−${o.refundAmount.toWon()}", valueColor = BcColor.ErrorText, labelColor = BcColor.ErrorText)
                        }
                        AmountLine(if (o.status.step >= OrderStatus.PAID.step) "결제 금액" else "결제 예정", o.totalAmount.toWon(), emphasize = true)
                    }
                    // 고객 취소는 PLACED 에서만 노출. 실제 허용 여부는 서버가 판단한다.
                    if (o.status == OrderStatus.PLACED) {
                        Spacer(Modifier.height(12.dp))
                        BcButton("주문 취소", { vm.cancel() }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
                    }
                    error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText, modifier = Modifier.padding(top = 8.dp)) }
                    Spacer(Modifier.height(16.dp))
                    // TODO: COMPLETED 면 상품평 작성 진입
                }
                BottomActionBar {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BcButton(
                            "쇼퍼에게 문의",
                            { o.shopperPhone?.let { context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$it".toUri())) } },
                            Modifier.weight(1f), type = BcButtonType.Secondary, enabled = o.shopperPhone != null,
                        )
                        BcButton("배송 정보", { deliverySheet = true }, Modifier.weight(1f))
                    }
                }
                if (deliverySheet) {
                    ModalBottomSheet(onDismissRequest = { deliverySheet = false }, containerColor = BcColor.Background) {
                        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (o.receiveType == ReceiveType.DELIVERY) "배송 정보" else "픽업 정보", style = BcType.title18, color = BcColor.Text)
                            AmountLine("주문번호", "${o.id}")
                            AmountLine("수령 방식", o.receiveType.label)
                            o.address?.let { AmountLine("배송지", it) }
                            o.lockerName?.let { AmountLine("보관함", it) }
                            o.shopperName?.let { AmountLine("쇼퍼", "${NameMasker.mask(it)}님") }
                            // TODO: 길찾기(Google Maps SDK) — 추가 기능
                        }
                    }
                }
            }
        }
    }
}

/** 파란 헤더 카드: "주문번호 1024 · 문 앞 배송 / 장보는 중이에요 / 쇼퍼 박○○님이 …" + 6단계. */
@Composable
private fun StatusHero(o: OrderDetailDto) {
    val canceled = o.status == OrderStatus.CANCELED
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (canceled) BcColor.NeutralText else BcColor.Primary)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val receive = if (o.receiveType == ReceiveType.DELIVERY) "문 앞 배송" else "픽업존 수령"
        Text("주문번호 ${o.id} · $receive", style = BcType.caption11, color = BcColor.OnPrimary.copy(alpha = 0.8f))
        Text(o.status.headline(), style = BcType.title20, color = BcColor.OnPrimary)
        val sub = when {
            canceled -> "결제된 금액은 자동 환불돼요"
            o.shopperName != null && o.status == OrderStatus.SHOPPING -> "쇼퍼 ${NameMasker.mask(o.shopperName)}님이 ${o.storeName}에서 담고 있어요"
            o.shopperName != null -> "쇼퍼 ${NameMasker.mask(o.shopperName)}님이 맡았어요"
            else -> "곧 인증 쇼퍼가 배정돼요"
        }
        Text(sub, style = BcType.caption12, color = BcColor.OnPrimary.copy(alpha = 0.85f))
        if (!canceled) {
            Spacer(Modifier.height(12.dp))
            OrderStepper(stepperLabels, o.status.step, onDark = true)
        }
    }
}

