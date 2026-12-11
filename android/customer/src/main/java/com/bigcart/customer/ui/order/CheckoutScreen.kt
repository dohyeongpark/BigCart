package com.bigcart.customer.ui.order

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.AmountLine
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcChip
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.model.ReceiveType
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.LockerDto
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CheckoutUiState(
    val receiveType: ReceiveType = ReceiveType.DELIVERY,
    val address: String = "",
    val lockers: List<LockerDto> = emptyList(),
    val lockerId: Long? = null,
    /** 서버 견적. 금액은 이것만 표시한다. */
    val quote: QuoteResponse? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val createdOrderId: Long? = null,
)

@HiltViewModel
class CheckoutViewModel @Inject constructor(
    private val cart: CartRepository,
    private val orders: OrderRepository,
    private val products: ProductRepository,
    private val storeSelection: StoreSelection,
) : ViewModel() {
    private val _state = MutableStateFlow(CheckoutUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            products.getLockers(storeSelection.storeId.value).onSuccess { l -> _state.update { it.copy(lockers = l) } }
            refreshQuote()
        }
    }

    fun setReceiveType(t: ReceiveType) { _state.update { it.copy(receiveType = t) }; refreshQuote() }
    fun setAddress(v: String) = _state.update { it.copy(address = v) }
    fun setLocker(id: Long) { _state.update { it.copy(lockerId = id) }; refreshQuote() }

    private suspend fun items() = cart.getAll().map { OrderItemRequest(it.productId, it.quantity) }

    fun refreshQuote() = viewModelScope.launch {
        val s = _state.value
        // TODO: 배송지 좌표(Fused Location / 주소 검색)를 넣어 서버가 20km 판정을 하게 한다.
        orders.quote(QuoteRequest(storeSelection.storeId.value, s.receiveType, items(), address = s.address.ifBlank { null }, lockerId = s.lockerId))
            .onSuccess { q -> _state.update { it.copy(quote = q, error = null) } }
            .onFailure { e -> _state.update { it.copy(error = (e as? ApiException)?.code?.message ?: "견적을 불러오지 못했어요.") } }
    }

    fun placeOrder() {
        val s = _state.value
        when {
            s.receiveType == ReceiveType.DELIVERY && s.address.isBlank() -> { _state.update { it.copy(error = "배송 주소를 입력해 주세요.") }; return }
            s.receiveType == ReceiveType.PICKUP && s.lockerId == null -> { _state.update { it.copy(error = "보관함을 선택해 주세요.") }; return }
        }
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            orders.createOrder(
                CreateOrderRequest(
                    storeId = storeSelection.storeId.value, receiveType = s.receiveType, items = items(),
                    address = s.address.ifBlank { null }, lockerId = s.lockerId,
                ),
            ).onSuccess { id ->
                cart.clear()
                _state.update { it.copy(loading = false, createdOrderId = id) }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, error = (e as? ApiException)?.code?.message ?: "주문에 실패했어요.") }
            }
        }
    }
}

@Composable
fun CheckoutScreen(onBack: () -> Unit, onOrderPlaced: (Long) -> Unit, vm: CheckoutViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.createdOrderId) { s.createdOrderId?.let(onOrderPlaced) }
    val deliveryBlocked = s.quote?.deliveryAvailable == false

    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        DetailTopAppBar("주문서", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BcCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("수령 방식", style = BcType.body15Medium, color = BcColor.Text)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReceiveOption(
                            Icons.Outlined.LocalShipping, "문 앞 배송", "선택 매장 20km 이내",
                            selected = s.receiveType == ReceiveType.DELIVERY, enabled = !deliveryBlocked,
                            onClick = { vm.setReceiveType(ReceiveType.DELIVERY) }, modifier = Modifier.weight(1f),
                        )
                        ReceiveOption(
                            Icons.Outlined.Inventory2, "픽업존", "보관함에서 수령",
                            selected = s.receiveType == ReceiveType.PICKUP, enabled = true,
                            onClick = { vm.setReceiveType(ReceiveType.PICKUP) }, modifier = Modifier.weight(1f),
                        )
                    }
                    if (deliveryBlocked) {
                        Text(s.quote?.deliveryUnavailableReason ?: "선택한 매장에서 20km 이내만 배송할 수 있어요.", style = BcType.caption12, color = BcColor.ErrorText)
                    }
                    when (s.receiveType) {
                        ReceiveType.DELIVERY -> AddressField(s.address, vm::setAddress)
                        ReceiveType.PICKUP -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            s.lockers.forEach { l ->
                                BcChip(
                                    l.name + if (!l.available) " · 사용 중" else "",
                                    selected = s.lockerId == l.id, enabled = l.available, onClick = { vm.setLocker(l.id) },
                                )
                            }
                        }
                    }
                }
            }
            BcCard {
                Column {
                    Text("결제 금액", style = BcType.body15Medium, color = BcColor.Text, modifier = Modifier.padding(bottom = 8.dp))
                    val q = s.quote
                    if (q == null) {
                        Text("견적을 불러오는 중…", style = BcType.caption12, color = BcColor.Sub)
                    } else {
                        AmountLine("상품 금액", q.itemsAmount.toWon())
                        if (q.serviceFee > 0) AmountLine("대행 수수료", q.serviceFee.toWon())
                        if (q.deliveryFee > 0) AmountLine("배송비", q.deliveryFee.toWon())
                        AmountLine("결제 예정", q.totalAmount.toWon(), emphasize = true)
                        Text("품절 상품은 대체 없이 빠지고 차액은 자동 환불돼요", style = BcType.caption11, color = BcColor.Sub, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        }
        BottomActionBar {
            BcButton(
                s.quote?.let { "${it.totalAmount.toWon()} 결제하기" } ?: "결제하기",
                vm::placeOrder, Modifier.fillMaxWidth(), enabled = !s.loading && s.quote != null,
            )
        }
    }
}

@Composable
private fun ReceiveOption(icon: ImageVector, title: String, sub: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.clip(shape)
            .background(if (selected) BcColor.InfoSurface else BcColor.Background)
            .border(1.dp, if (selected) BcColor.Primary else BcColor.Line, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = if (!enabled) BcColor.Disabled else if (selected) BcColor.Primary else BcColor.NeutralText)
        Text(title, style = BcType.body14Medium, color = if (!enabled) BcColor.Disabled else BcColor.Text)
        Text(sub, style = BcType.caption11, color = BcColor.Sub)
    }
}

@Composable
private fun AddressField(value: String, onChange: (String) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxWidth().clip(shape).background(BcColor.Surface).padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        if (value.isEmpty()) Text("배송 주소를 입력하세요", style = BcType.body14Regular, color = BcColor.Sub)
        BasicTextField(value, onChange, textStyle = BcType.body14Regular.copy(color = BcColor.Text), modifier = Modifier.fillMaxWidth())
    }
}
