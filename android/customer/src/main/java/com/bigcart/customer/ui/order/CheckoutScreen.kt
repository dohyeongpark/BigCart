package com.bigcart.customer.ui.order

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcBottomSheet
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcTextField
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.location.AddressLocator
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.location.distanceMeters
import com.bigcart.customer.data.location.formatDistance
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.auth.PostcodeSearchDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

data class CheckoutUiState(
    /** 문 앞 배송 주소. 수령 방식은 문 앞 배송 하나뿐이다. */
    val address: String = "",
    /** 배송 요청 사항(주문 requestNote). 비면 보내지 않는다. */
    val requestNote: String = "",
    /** 주문할 상품(로컬 장바구니). 이름·수량·표시 단가만 쓰고 금액 합계는 [quote] 값을 쓴다. */
    val items: List<CartItemEntity> = emptyList(),
    /** 서버 견적. 금액은 이것만 표시한다. */
    val quote: QuoteResponse? = null,
    /** 매장에서 배송지까지 직선 거리(m). 안내 표시용이고 배송 가능 여부는 [quote] 의 서버 판정을 쓴다. */
    val storeDistanceM: Double? = null,
    /** 배송 주소를 바꾸는 시트가 열려 있다. */
    val addressSheet: Boolean = false,
    /** 배달 받을 30분 구간. null 이면 가능한 빨리. */
    val deliverySlot: DeliverySlot? = null,
    /** 시간 선택 시트에 보여 줄 날짜들. null 이면 시트가 닫혀 있다. */
    val timeSheet: List<DeliveryDay>? = null,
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
    private val products: ProductRepository,
) : ViewModel() {
    /** 배달 시간은 기기 시간대와 상관없이 매장이 있는 한국 시간으로 센다. 테스트에서 바꾼다. */
    internal var clock: Clock = Clock.system(ZoneId.of("Asia/Seoul"))

    private val _state = MutableStateFlow(CheckoutUiState())
    val state = _state.asStateFlow()

    init {
        refreshQuote()
    }

    fun setAddress(v: String) = _state.update { it.copy(address = v, error = null) }

    fun openAddressSheet() = _state.update { it.copy(addressSheet = true) }

    fun closeAddressSheet() = _state.update { it.copy(addressSheet = false) }

    /** 시트에서 고른 주소로 바로 좌표·견적(서버 20km 판정)을 받아 "매장에서 N km · 배송 가능"을 보여 준다. */
    fun confirmAddress(address: String, requestNote: String) {
        _state.update {
            it.copy(
                address = address.trim(), requestNote = requestNote.trim(), addressSheet = false,
                storeDistanceM = null, error = null,
            )
        }
        if (address.isBlank()) return
        viewModelScope.launch {
            val point = locator.locate(address.trim())
            if (point == null) {
                _state.update { it.copy(error = ADDRESS_NOT_FOUND) }
                return@launch
            }
            quoteFor(address.trim(), point)
        }
    }

    fun openTimeSheet() = _state.update { it.copy(timeSheet = deliveryDays(LocalDateTime.now(clock))) }

    fun closeTimeSheet() = _state.update { it.copy(timeSheet = null) }

    fun setDeliverySlot(slot: DeliverySlot?) = _state.update { it.copy(deliverySlot = slot, timeSheet = null, error = null) }

    private suspend fun items() = cart.getForOrder().map { OrderItemRequest(it.productId, it.quantity) }

    /** 주소 없이 받는 첫 견적(상품 금액·수수료 표시용). 20km 판정은 주소를 정하거나 주문할 때 좌표를 넣어 다시 받는다. */
    fun refreshQuote() = viewModelScope.launch {
        val entities = cart.getForOrder()
        _state.update { it.copy(items = entities) }
        orders.quote(QuoteRequest(storeSelection.storeId.value, entities.map { OrderItemRequest(it.productId, it.quantity) }))
            .onSuccess { q -> _state.update { it.copy(quote = q, error = null) } }
            .onFailure { e -> _state.update { it.copy(error = (e as? ApiException)?.code?.message ?: "견적을 불러오지 못했어요.") } }
    }

    /** 좌표를 넣은 견적. 실패하면 null 을 돌려주고 오류를 띄운다. */
    private suspend fun quoteFor(address: String, point: LatLng): QuoteResponse? {
        val storeId = storeSelection.storeId.value
        val distance = products.getStores().getOrNull()?.firstOrNull { it.id == storeId }
            ?.let { distanceMeters(LatLng(it.latitude, it.longitude), point) }
        return orders.quote(QuoteRequest(storeId, items(), address, point.latitude, point.longitude))
            .onSuccess { q -> _state.update { it.copy(quote = q, storeDistanceM = distance) } }
            .onFailure { e -> _state.update { it.copy(error = (e as? ApiException)?.code?.message ?: "견적을 불러오지 못했어요.") } }
            .getOrNull()
    }

    /**
     * 주소 → 좌표 → 좌표를 넣은 견적(서버 20km 판정) → 주문. 금액·배송 가능 여부는 서버 값만 쓴다.
     * 좌표를 못 찾으면 주문하지 않는다(서버가 좌표 없는 주문을 INVALID_INPUT 으로 거절한다).
     */
    fun placeOrder() {
        val s = _state.value
        val address = s.address.trim()
        if (address.isEmpty()) { _state.update { it.copy(error = "배송 주소를 입력해 주세요.") }; return }
        if (s.deliverySlot?.isSelectable(LocalDateTime.now(clock)) == false) {
            _state.update { it.copy(error = DELIVERY_TIME_PASSED) }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val point = locator.locate(address)
            if (point == null) {
                _state.update { it.copy(loading = false, error = ADDRESS_NOT_FOUND) }
                return@launch
            }
            val quote = quoteFor(address, point)
            if (quote == null || !quote.deliveryAvailable) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            // TODO(B-서버): 주문 API 에 배달 희망 시간 항목이 없어 s.deliverySlot 은 아직 보내지 않는다. 항목이 생기면 여기서 함께 보낸다. TODO(명세 9장)
            orders.createOrder(
                CreateOrderRequest(
                    storeId = storeSelection.storeId.value, items = items(),
                    address = address, latitude = point.latitude, longitude = point.longitude,
                    requestNote = s.requestNote.trim().ifEmpty { null },
                ),
            ).onSuccess { id ->
                cart.removeOrdered()
                _state.update { it.copy(loading = false, createdOrderId = id) }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, error = (e as? ApiException)?.code?.message ?: "주문에 실패했어요.") }
            }
        }
    }
}

internal const val ADDRESS_NOT_FOUND = "주소를 찾지 못했어요. 도로명 주소로 다시 입력해 주세요."
internal const val DELIVERY_TIME_PASSED = "고른 배달 시간을 더는 쓸 수 없어요. 시간을 다시 골라 주세요."

@Composable
fun CheckoutScreen(onBack: () -> Unit, onOrderPlaced: (Long) -> Unit, vm: CheckoutViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.createdOrderId) { s.createdOrderId?.let(onOrderPlaced) }
    Box(Modifier.fillMaxSize()) {
        CheckoutContent(
            s, onBack,
            onChangeAddress = vm::openAddressSheet,
            onOpenTime = vm::openTimeSheet,
            onPlaceOrder = vm::placeOrder,
        )
        if (s.addressSheet) AddressSheet(s.address, s.requestNote, vm::confirmAddress, vm::closeAddressSheet)
        s.timeSheet?.let { DeliveryTimeSheet(it, s.deliverySlot, vm::setDeliverySlot, vm::closeTimeSheet) }
    }
}

/** 주문서 시안(2026-12-21): 문 앞 배송 → 주문 상품 → 결제 예정 금액 → 하단 "N원 주문하기". */
@Composable
internal fun CheckoutContent(
    s: CheckoutUiState,
    onBack: () -> Unit,
    onChangeAddress: () -> Unit,
    onOpenTime: () -> Unit,
    onPlaceOrder: () -> Unit,
) {
    val deliveryBlocked = s.quote?.deliveryAvailable == false
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("주문서", onBack)
        HorizontalDivider(color = BcColor.Line)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = BcSpace.lg.dp + BcSpace.sm.dp, vertical = BcSpace.lg.dp + BcSpace.sm.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
        ) {
            // 문 앞 배송
            Text("문 앞 배송", style = BcType.title20, color = BcColor.Navy)
            AddressCard(s.address, s.requestNote, onChangeAddress)
            DeliveryRangeLine(s.quote, s.storeDistanceM, hasAddress = s.address.isNotBlank())
            // 시안에는 없지만 배달 희망 시간(30분 단위) 선택을 유지한다.
            DeliveryTimeCard(s.deliverySlot, onOpenTime)

            // 주문 상품
            Row(Modifier.fillMaxWidth().padding(top = BcSpace.sm.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("주문 상품", style = BcType.title20, color = BcColor.Navy, modifier = Modifier.weight(1f))
                Text("총 ${s.items.sumOf { it.quantity }}개", style = BcType.body14Regular, color = BcColor.Sub)
            }
            Column(verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                s.items.forEach { OrderLine(it) }
            }
            HorizontalDivider(color = BcColor.Line)

            // 결제 예정 금액
            Text("결제 예정 금액", style = BcType.title20, color = BcColor.Navy)
            val q = s.quote
            if (q == null) {
                Text("견적을 불러오는 중…", style = BcType.body14Regular, color = BcColor.Sub)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                    FeeLine("상품 금액", q.itemsAmount.toWon())
                    // TODO(명세 9장): 수수료율은 서버 정책(10%)을 글자로만 적었다. 서버가 비율을 주면 그 값을 쓴다.
                    FeeLine("대행 수수료 (10%)", q.serviceFee.toWon())
                    FeeLine("배송비", q.deliveryFee.toWon())
                    // TODO(B-서버): 견적 응답에 등급 할인 항목이 없어 0원으로 둔다. 항목이 생기면 그 값을 표시한다. TODO(명세 9장)
                    FeeLine("등급 할인", 0.toWon())
                }
                HorizontalDivider(color = BcColor.Line, modifier = Modifier.padding(vertical = BcSpace.sm.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("총 결제 예정 금액", style = BcType.price, color = BcColor.Navy, modifier = Modifier.weight(1f))
                    Text(q.totalAmount.toWon(), style = BcType.title24, color = BcColor.Navy)
                }
                Text("품절 상품 금액은 자동으로 환불돼요.", style = BcType.caption12, color = BcColor.Sub)
            }
            s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        }
        HorizontalDivider(color = BcColor.Line)
        BottomActionBar {
            BcButton(
                s.quote?.let { "${it.totalAmount.toWon()} 주문하기" } ?: "주문하기",
                onPlaceOrder, Modifier.fillMaxWidth(), enabled = !s.loading && s.quote != null && !deliveryBlocked,
            )
        }
    }
}

/** 회색 주소 카드: "배송 주소" + 주소 + 요청 사항, 오른쪽 흰 "변경" 버튼. */
@Composable
private fun AddressCard(address: String, requestNote: String, onChange: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface)
            .padding(horizontal = BcSpace.lg.dp + BcSpace.xs.dp, vertical = BcSpace.lg.dp + BcSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            Text("배송 주소", style = BcType.label12, color = BcColor.Sub)
            if (address.isBlank()) {
                Text("배송 주소를 입력해 주세요", style = BcType.title18, color = BcColor.Sub)
            } else {
                Text(address, style = BcType.title18, color = BcColor.Navy)
            }
            Text(
                requestNote.ifBlank { "배송 요청 사항이 없어요" },
                style = BcType.caption12, color = BcColor.Sub,
            )
        }
        BcButton("변경", onChange, Modifier.padding(start = BcSpace.md.dp), type = BcButtonType.Secondary)
    }
}

/** "매장에서 4.8km · 배송 가능". 가능 여부는 서버 견적 판정, 거리는 기기에서 잰 안내용 직선 거리. */
@Composable
private fun DeliveryRangeLine(quote: QuoteResponse?, distanceM: Double?, hasAddress: Boolean) {
    val distance = distanceM?.let { "매장에서 ${formatDistance(it)} · " }.orEmpty()
    when {
        !hasAddress || distanceM == null || quote == null ->
            Text("선택한 매장에서 20km 이내만 배송할 수 있어요", style = BcType.caption12, color = BcColor.Sub)
        quote.deliveryAvailable ->
            Text("${distance}배송 가능", style = BcType.label12, color = BcColor.SuccessText)
        else -> Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Text("${distance}배송 불가", style = BcType.label12, color = BcColor.ErrorText)
            Text(
                quote.deliveryUnavailableReason ?: "선택한 매장에서 20km 이내만 배송할 수 있어요.",
                style = BcType.caption12, color = BcColor.ErrorText,
            )
        }
    }
}

/** 상품 한 줄: 이름 · 수량 · 표시 단가. TODO(B-서버): 견적 응답에 품목별 금액이 없어 장바구니에 담을 때의 단가를 보여 준다. */
@Composable
private fun OrderLine(item: CartItemEntity) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(item.name, style = BcType.body15Regular, color = BcColor.Text, modifier = Modifier.weight(1f), maxLines = 1)
        Text("${item.quantity}개", style = BcType.body14Regular, color = BcColor.Sub, modifier = Modifier.padding(horizontal = BcSpace.lg.dp))
        Text(item.price.toWon(), style = BcType.price, color = BcColor.Text)
    }
}

@Composable
private fun FeeLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = BcType.body15Regular, color = BcColor.Sub)
        Text(value, style = BcType.body15Regular, color = BcColor.Text)
    }
}

/** 배송 주소·요청 사항을 바꾸는 시트. 주소는 우편번호 검색이나 직접 입력. */
@Composable
private fun AddressSheet(address: String, requestNote: String, onConfirm: (String, String) -> Unit, onDismiss: () -> Unit) {
    var draftAddress by remember { mutableStateOf(address) }
    var draftNote by remember { mutableStateOf(requestNote) }
    var searching by remember { mutableStateOf(false) }
    BcBottomSheet(onDismiss) {
        Text("배송 주소", style = BcType.title18, color = BcColor.Text)
        Text("선택한 매장에서 20km 이내만 배송할 수 있어요", style = BcType.caption12, color = BcColor.Sub)
        BcTextField(draftAddress, { draftAddress = it }, "주소")
        BcButton("주소 검색", { searching = true }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
        BcTextField(draftNote, { draftNote = it }, "배송 요청 사항 (예: 문 앞에 놓아 주세요)")
        BcButton("이 주소로 받기", { onConfirm(draftAddress, draftNote) }, Modifier.fillMaxWidth(), enabled = draftAddress.isNotBlank())
    }
    if (searching) {
        PostcodeSearchDialog(onSelected = { draftAddress = it.address; searching = false }, onDismiss = { searching = false })
    }
}

private val previewItems = listOf(
    CartItemEntity(1, 1, "플레인 베이글 12입", 8_990, 1),
    CartItemEntity(2, 1, "무항생제 특란 30구", 9_490, 1),
    CartItemEntity(3, 1, "그릭요거트 1kg", 7_980, 1),
    CartItemEntity(4, 1, "우유 2.3L×2", 7_980, 1),
)

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun CheckoutContentPreview() = BigCartTheme {
    CheckoutContent(
        CheckoutUiState(
            address = "대구 수성구 · 101동 1203호", requestNote = "공동현관을 지나 집 문 앞에 놓아 주세요.",
            items = previewItems, quote = QuoteResponse(34_440, 3_500, 3_500, 41_440), storeDistanceM = 4_800.0,
        ),
        {}, {}, {}, {},
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun CheckoutContentLoadingPreview() = BigCartTheme {
    CheckoutContent(CheckoutUiState(items = previewItems), {}, {}, {}, {})
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun CheckoutContentOutOfRangePreview() = BigCartTheme {
    CheckoutContent(
        CheckoutUiState(
            address = "서울 중구 세종대로 110", items = previewItems, storeDistanceM = 236_000.0,
            quote = QuoteResponse(34_440, 3_500, 3_500, 41_440, deliveryAvailable = false, deliveryUnavailableReason = "선택한 매장에서 20km 이내만 배송할 수 있어요."),
            error = null,
        ),
        {}, {}, {}, {},
    )
}
