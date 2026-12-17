package com.bigcart.customer.ui.order

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.AmountLine
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.location.AddressLocator
import com.bigcart.customer.data.repository.OrderRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CheckoutUiState(
    /** 문 앞 배송 주소. 수령 방식은 문 앞 배송 하나뿐이다. */
    val address: String = "",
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
    private val storeSelection: StoreSelection,
    private val locator: AddressLocator,
) : ViewModel() {
    private val _state = MutableStateFlow(CheckoutUiState())
    val state = _state.asStateFlow()

    init {
        refreshQuote()
    }

    fun setAddress(v: String) = _state.update { it.copy(address = v, error = null) }

    private suspend fun items() = cart.getAll().map { OrderItemRequest(it.productId, it.quantity) }

    /** 주소 없이 받는 첫 견적(상품 금액·수수료 표시용). 20km 판정은 주문 버튼에서 좌표를 넣어 다시 받는다. */
    fun refreshQuote() = viewModelScope.launch {
        orders.quote(QuoteRequest(storeSelection.storeId.value, items()))
            .onSuccess { q -> _state.update { it.copy(quote = q, error = null) } }
            .onFailure { e -> _state.update { it.copy(error = (e as? ApiException)?.code?.message ?: "견적을 불러오지 못했어요.") } }
    }

    /**
     * 주소 → 좌표 → 좌표를 넣은 견적(서버 20km 판정) → 주문. 금액·배송 가능 여부는 서버 값만 쓴다.
     * 좌표를 못 찾으면 주문하지 않는다(서버가 좌표 없는 주문을 INVALID_INPUT 으로 거절한다).
     */
    fun placeOrder() {
        val s = _state.value
        val address = s.address.trim()
        if (address.isEmpty()) { _state.update { it.copy(error = "배송 주소를 입력해 주세요.") }; return }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val point = locator.locate(address)
            if (point == null) {
                _state.update { it.copy(loading = false, error = ADDRESS_NOT_FOUND) }
                return@launch
            }
            val storeId = storeSelection.storeId.value
            val items = items()
            val quote = orders.quote(QuoteRequest(storeId, items, address, point.latitude, point.longitude)).getOrElse { e ->
                _state.update { it.copy(loading = false, error = (e as? ApiException)?.code?.message ?: "견적을 불러오지 못했어요.") }
                return@launch
            }
            _state.update { it.copy(quote = quote) }
            if (!quote.deliveryAvailable) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            orders.createOrder(
                CreateOrderRequest(
                    storeId = storeId, items = items,
                    address = address, latitude = point.latitude, longitude = point.longitude,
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

internal const val ADDRESS_NOT_FOUND = "주소를 찾지 못했어요. 도로명 주소로 다시 입력해 주세요."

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
                    Text("문 앞 배송", style = BcType.body15Medium, color = BcColor.Text)
                    Text("선택한 매장에서 20km 이내만 배송할 수 있어요", style = BcType.caption12, color = BcColor.Sub)
                    AddressField(s.address, vm::setAddress)
                    if (deliveryBlocked) {
                        Text(s.quote?.deliveryUnavailableReason ?: "선택한 매장에서 20km 이내만 배송할 수 있어요.", style = BcType.caption12, color = BcColor.ErrorText)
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
                vm::placeOrder, Modifier.fillMaxWidth(), enabled = !s.loading && s.quote != null && !deliveryBlocked,
            )
        }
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
