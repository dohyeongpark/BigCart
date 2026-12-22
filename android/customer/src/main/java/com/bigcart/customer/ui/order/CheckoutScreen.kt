package com.bigcart.customer.ui.order

import androidx.activity.compose.BackHandler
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
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcFilledField
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.customer.data.SavedAddress
import com.bigcart.customer.data.SavedAddresses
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/** 주문서 안에서 바뀌는 단계(시안 2026-12-21 03_일반_주문서). 같은 화면의 상태라 NavHost 경로를 따로 두지 않는다. */
enum class CheckoutStep { Form, Calendar, AddressList, AddressEdit }

data class CheckoutUiState(
    /** 문 앞 배송 주소. 수령 방식은 문 앞 배송 하나뿐이다. */
    val address: String = "",
    /** 배송 요청 사항(주문 requestNote). 비면 보내지 않는다. */
    val requestNote: String = "",
    /**
     * 주문할 상품. 주문서를 열 때 장바구니에서 읽어 고정한다(그 뒤 동기화로 장바구니가 바뀌어도 화면에 보이는 것만 주문한다).
     * 이름·수량·표시 단가만 쓰고 금액 합계는 [quote] 값을 쓴다.
     */
    val items: List<CartItemEntity> = emptyList(),
    /** 서버 견적. 금액은 이것만 표시한다. */
    val quote: QuoteResponse? = null,
    /** 매장에서 배송지까지 직선 거리(m). 안내 표시용이고 배송 가능 여부는 [quote] 의 서버 판정을 쓴다. */
    val storeDistanceM: Double? = null,
    /** (이전 시안) 배송 주소 시트. 12-21 시안부터는 [step] 의 AddressList·AddressEdit 를 쓴다. */
    val addressSheet: Boolean = false,
    /** (이전 시안) 배달 받을 30분 구간. 12-21 시안부터는 [deliveryDate]·[checkoutSlot] 를 쓴다. */
    val deliverySlot: DeliverySlot? = null,
    /** (이전 시안) 시간 선택 시트에 보여 줄 날짜들. */
    val timeSheet: List<DeliveryDay>? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val createdOrderId: Long? = null,

    // ---- 12-21 시안 ----
    val step: CheckoutStep = CheckoutStep.Form,
    /** 고른 배송 날짜. null 이면 시간대·결제 버튼이 비활성화. */
    val deliveryDate: LocalDate? = null,
    /** 고른 2시간 배송 시간대. null 이면 결제 버튼 비활성화. */
    val checkoutSlot: CheckoutSlot? = null,
    /** 지금 고른 배송지(목록의 한 곳). 기본 배송지면 "기본 배송지" 표시. */
    val selectedAddress: SavedAddress? = null,
    val savedAddresses: List<SavedAddress> = emptyList(),
    /** 주문 접수 화면의 결제 금액·요일(주문 뒤 장바구니가 비어도 보이게 남겨 둔다). */
    val placedTotal: Int? = null,
    val placedDate: LocalDate? = null,
) {
    /** 날짜와 시간대를 모두 골라야 결제할 수 있다. */
    val scheduleReady: Boolean get() = deliveryDate != null && checkoutSlot != null
}

@HiltViewModel
class CheckoutViewModel @Inject constructor(
    private val cart: CartRepository,
    private val orders: OrderRepository,
    private val storeSelection: StoreSelection,
    private val locator: AddressLocator,
    private val products: ProductRepository,
    private val addressBook: SavedAddresses = SavedAddresses(),
) : ViewModel() {
    /** 배달 시간은 기기 시간대와 상관없이 매장이 있는 한국 시간으로 센다. 테스트에서 바꾼다. */
    internal var clock: Clock = Clock.system(ZoneId.of("Asia/Seoul"))

    private val _state = MutableStateFlow(CheckoutUiState())
    val state = _state.asStateFlow()

    init {
        refreshQuote()
        viewModelScope.launch { addressBook.items.collect { list -> _state.update { it.copy(savedAddresses = list) } } }
    }

    fun now(): LocalDateTime = LocalDateTime.now(clock)

    fun setAddress(v: String) = _state.update { it.copy(address = v, error = null) }

    /** 화면을 처음 열 때 기본 배송지를 고른다(시안: 기본 배송지가 미리 선택됨). 좌표·20km 판정은 결제할 때 한다. */
    fun useDefaultAddressIfEmpty() {
        val s = _state.value
        if (s.address.isNotBlank() || s.selectedAddress != null) return
        val default = addressBook.items.value.firstOrNull { it.isDefault } ?: return
        _state.update { it.copy(selectedAddress = default, address = default.full) }
    }

    fun openAddressSheet() = _state.update { it.copy(step = CheckoutStep.AddressList) }

    fun closeAddressSheet() = _state.update { it.copy(addressSheet = false, step = CheckoutStep.Form) }

    fun openStep(step: CheckoutStep) = _state.update { it.copy(step = step, error = null) }

    /** 주문서 안의 뒤로 가기: 새 배송지 → 배송지 목록, 목록·달력 → 주문서. */
    fun backStep() = _state.update {
        it.copy(step = if (it.step == CheckoutStep.AddressEdit) CheckoutStep.AddressList else CheckoutStep.Form)
    }

    /** 배송지 목록에서 "이 배송지로 주문": 그 주소로 바꾸고 날짜·시간을 다시 고르게 한다(시안 CheckoutAlternateAddress). */
    fun chooseAddress(item: SavedAddress) {
        _state.update { it.copy(selectedAddress = item, step = CheckoutStep.Form, deliveryDate = null, checkoutSlot = null) }
        confirmAddress(item.full, _state.value.requestNote)
    }

    /** 새 배송지 "이 주소로 주문": 목록에 더하고 그 주소로 주문한다. */
    fun addAddressAndChoose(zonecode: String, roadAddress: String, detail: String) {
        if (roadAddress.isBlank()) { _state.update { it.copy(error = "도로명 주소를 입력해 주세요.") }; return }
        chooseAddress(addressBook.add(zonecode, roadAddress, detail))
    }

    /** 고른 주소로 바로 좌표·견적(서버 20km 판정)을 받아 "매장에서 N km · 배송 가능"을 보여 준다. */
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

    /** 12-21 시안: "배송 날짜 선택" → 달력. */
    fun openTimeSheet() = _state.update { it.copy(step = CheckoutStep.Calendar, error = null) }

    fun closeTimeSheet() = _state.update { it.copy(timeSheet = null) }

    fun setDeliverySlot(slot: DeliverySlot?) = _state.update { it.copy(deliverySlot = slot, timeSheet = null, error = null) }

    /** 달력에서 날짜 확정 → 주문서로 돌아가 그날 시간대를 보여 준다. 다른 날이면 시간대는 다시 고른다. */
    fun selectDate(date: LocalDate) = _state.update {
        it.copy(deliveryDate = date, checkoutSlot = it.checkoutSlot?.takeIf { s -> s.date == date }, step = CheckoutStep.Form, error = null)
    }

    fun selectSlot(slot: CheckoutSlot) {
        if (slot.isClosed(now())) { _state.update { it.copy(error = DELIVERY_TIME_PASSED) }; return }
        _state.update { it.copy(checkoutSlot = slot, error = null) }
    }

    private fun List<CartItemEntity>.toRequest() = map { OrderItemRequest(it.productId, it.quantity) }

    /** 주소 없이 받는 첫 견적(상품 금액·수수료 표시용). 20km 판정은 주소를 정하거나 주문할 때 좌표를 넣어 다시 받는다. */
    fun refreshQuote() = viewModelScope.launch {
        val entities = cart.getForOrder()
        _state.update { it.copy(items = entities) }
        orders.quote(QuoteRequest(storeSelection.storeId.value, entities.toRequest()))
            .onSuccess { q -> _state.update { it.copy(quote = q, error = null) } }
            .onFailure { e -> _state.update { it.copy(error = (e as? ApiException)?.code?.message ?: "견적을 불러오지 못했어요.") } }
    }

    /** 좌표를 넣은 견적. 실패하면 null 을 돌려주고 오류를 띄운다. */
    private suspend fun quoteFor(address: String, point: LatLng): QuoteResponse? {
        val storeId = storeSelection.storeId.value
        val distance = products.getStores().getOrNull()?.firstOrNull { it.id == storeId }
            ?.let { distanceMeters(LatLng(it.latitude, it.longitude), point) }
        return orders.quote(QuoteRequest(storeId, _state.value.items.toRequest(), address, point.latitude, point.longitude))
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
        if (s.deliverySlot?.isSelectable(now()) == false || s.checkoutSlot?.isClosed(now()) == true) {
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
            // TODO(B-서버): 주문 API 에 배송 날짜·시간대 항목이 없어 s.deliveryDate·s.checkoutSlot 은 아직 보내지 않는다. TODO(명세 9장)
            orders.createOrder(
                CreateOrderRequest(
                    storeId = storeSelection.storeId.value, items = s.items.toRequest(),
                    address = address, latitude = point.latitude, longitude = point.longitude,
                    requestNote = s.requestNote.trim().ifEmpty { null },
                ),
            ).onSuccess { id ->
                cart.removeOrdered(s.items)
                _state.update { it.copy(loading = false, createdOrderId = id, placedTotal = quote.totalAmount, placedDate = it.deliveryDate) }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, error = (e as? ApiException)?.code?.message ?: "주문에 실패했어요.") }
            }
        }
    }
}

internal const val ADDRESS_NOT_FOUND = "주소를 찾지 못했어요. 도로명 주소로 다시 입력해 주세요."
internal const val DELIVERY_TIME_PASSED = "고른 배달 시간을 더는 쓸 수 없어요. 시간을 다시 골라 주세요."

/**
 * 주문서. 결제가 끝나면 같은 자리에서 "주문 접수" 화면을 보여 주고, [주문 상세 보기] 로 [onOrderPlaced] 한다.
 * [onDone] 은 주문 접수 화면의 뒤로 가기(메인으로).
 */
@Composable
fun CheckoutScreen(
    onBack: () -> Unit,
    onOrderPlaced: (Long) -> Unit,
    onDone: () -> Unit = onBack,
    vm: CheckoutViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.useDefaultAddressIfEmpty() }
    val placedId = s.createdOrderId
    if (placedId != null) {
        BackHandler { onDone() }
        CheckoutPlacedContent(placedId, s.placedTotal, s.placedDate, onBack = onDone, onDetail = { onOrderPlaced(placedId) })
        return
    }
    BackHandler(enabled = s.step != CheckoutStep.Form) { vm.backStep() }
    when (s.step) {
        CheckoutStep.Form -> CheckoutContent(
            s, onBack,
            onChangeAddress = vm::openAddressSheet,
            onOpenTime = vm::openTimeSheet,
            onPlaceOrder = vm::placeOrder,
            onSelectSlot = vm::selectSlot,
            now = vm.now(),
        )
        CheckoutStep.Calendar -> CheckoutCalendar(
            YearMonth.from(s.deliveryDate ?: vm.now().toLocalDate()), vm.now(), s.deliveryDate,
            onBack = vm::backStep, onSelect = vm::selectDate,
        )
        CheckoutStep.AddressList -> AddressListContent(
            s.savedAddresses, onBack = vm::backStep, onChoose = vm::chooseAddress,
            onNew = { vm.openStep(CheckoutStep.AddressEdit) },
        )
        CheckoutStep.AddressEdit -> AddressEditContent(onBack = vm::backStep, error = s.error, onSubmit = vm::addAddressAndChoose)
    }
}

/**
 * 주문서 시안(2026-12-21): 배송 날짜 → 배송 시간(14·16·18시, 마감 표시) → 배송지(배송지 변경) → 결제 예정 금액
 * → 하단 "N원 결제하기"(날짜·시간 고르기 전에는 회색 안내).
 */
@Composable
internal fun CheckoutContent(
    s: CheckoutUiState,
    onBack: () -> Unit,
    onChangeAddress: () -> Unit,
    onOpenTime: () -> Unit,
    onPlaceOrder: () -> Unit,
    onSelectSlot: (CheckoutSlot) -> Unit = {},
    now: LocalDateTime = LocalDateTime.now(ZoneId.of("Asia/Seoul")),
) {
    val deliveryBlocked = s.quote?.deliveryAvailable == false
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("주문서", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = BcSpace.lg.dp + BcSpace.sm.dp, vertical = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            CheckoutSectionTitle("배송 날짜")
            CheckoutDateField(s.deliveryDate, onOpenTime)

            CheckoutSectionTitle("배송 시간")
            val date = s.deliveryDate
            if (date == null) Text("배송 날짜를 고르면 시간을 선택할 수 있어요.", style = BcType.body14Regular, color = BcColor.Sub)
            Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                if (date == null) {
                    CHECKOUT_SLOT_STARTS.forEach { start ->
                        val label = CheckoutSlot(LocalDate.MIN, start).label
                        CheckoutSlotRow(label, enabled = false, closed = false, selected = false) {}
                    }
                } else {
                    checkoutSlots(date).forEach { slot ->
                        CheckoutSlotRow(slot.label, enabled = true, closed = slot.isClosed(now), selected = slot == s.checkoutSlot) { onSelectSlot(slot) }
                    }
                }
            }

            AddressCard(s.selectedAddress, s.address, onChangeAddress)
            DeliveryRangeLine(s.quote, s.storeDistanceM, hasAddress = s.address.isNotBlank())

            // 결제 예정 금액
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface)
                    .padding(BcSpace.lg.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
            ) {
                Text("결제 예정 금액", style = BcType.title20, color = BcColor.Navy)
                val q = s.quote
                if (q == null) {
                    Text("견적을 불러오는 중…", style = BcType.body14Regular, color = BcColor.Sub)
                } else {
                    FeeLine("상품가", q.itemsAmount.toWon())
                    // TODO(명세 9장): 수수료율은 서버 정책(10%)을 글자로만 적었다. 서버가 비율을 주면 그 값을 쓴다.
                    FeeLine("대행 수수료 (10%)", q.serviceFee.toWon())
                    FeeLine("배송비", q.deliveryFee.toWon())
                    // TODO(B-서버): 견적 응답에 등급 할인 항목이 없어 0원으로 둔다. 항목이 생기면 그 값을 표시한다. TODO(명세 9장)
                    FeeLine("등급 할인", 0.toWon())
                    HorizontalDivider(color = BcColor.Line)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("총 결제 예정 금액", style = BcType.price, color = BcColor.Navy, modifier = Modifier.weight(1f))
                        Text(q.totalAmount.toWon(), style = BcType.title20, color = BcColor.Navy)
                    }
                    Text("품절 상품 금액은 자동으로 환불돼요.", style = BcType.caption12, color = BcColor.Sub)
                }
            }

            // 주문 상품(이전 시안에서 이어 온 목록)
            if (s.items.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(top = BcSpace.sm.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("주문 상품", style = BcType.title18, color = BcColor.Navy, modifier = Modifier.weight(1f))
                    Text("총 ${s.items.sumOf { it.quantity }}개", style = BcType.body14Regular, color = BcColor.Sub)
                }
                s.items.forEach { OrderLine(it) }
            }
            s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        }
        BottomActionBar {
            val q = s.quote
            when {
                s.deliveryDate == null -> com.bigcart.customer.ui.groupbuy.SplitDisabledBar("배송 날짜와 시간을 선택해 주세요")
                s.checkoutSlot == null -> com.bigcart.customer.ui.groupbuy.SplitDisabledBar("배송 시간을 선택해 주세요")
                else -> BcButton(
                    q?.let { "${it.totalAmount.toWon()} 결제하기" } ?: "결제하기",
                    onPlaceOrder, Modifier.fillMaxWidth(), enabled = !s.loading && q != null && !deliveryBlocked,
                )
            }
        }
    }
}

/** 연파랑 배송지 카드: "배송지" (+ 기본 배송지), 주소, 받는 사람, [배송지 변경]. */
@Composable
private fun AddressCard(selected: SavedAddress?, address: String, onChange: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.InfoSurface)
            .padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("배송지", style = BcType.title20, color = BcColor.Navy, modifier = Modifier.weight(1f))
            if (selected?.isDefault == true) Text("기본 배송지", style = BcType.caption12, color = BcColor.Primary)
        }
        val shown = selected?.display ?: address
        Text(shown.ifBlank { "배송지를 선택해 주세요" }, style = BcType.body15Regular, color = if (shown.isBlank()) BcColor.Sub else BcColor.Text)
        selected?.recipient?.let { Text(it, style = BcType.body14Regular, color = BcColor.Sub) }
        BcButton("배송지 변경", onChange, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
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
        Text(label, style = BcType.body15Medium, color = BcColor.Text)
        Text(value, style = BcType.body15Regular, color = BcColor.Sub)
    }
}

/** 배송지 변경(시안 CheckoutAddressList): 저장된 배송지마다 [이 배송지로 주문], 아래 [새 배송지 입력]. */
@Composable
internal fun AddressListContent(items: List<SavedAddress>, onBack: () -> Unit, onChoose: (SavedAddress) -> Unit, onNew: () -> Unit) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("배송지 변경", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp + BcSpace.sm.dp, vertical = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
        ) {
            items.forEach { item ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.lg.dp),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
                ) {
                    Text(item.label, style = BcType.title20, color = BcColor.Navy)
                    Text(item.display, style = BcType.body15Regular, color = BcColor.Text)
                    BcButton("이 배송지로 주문", { onChoose(item) }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
                }
            }
        }
        BottomActionBar { BcButton("새 배송지 입력", onNew, Modifier.fillMaxWidth()) }
    }
}

/** 새 배송지(시안 CheckoutAddressEdit): 우편번호 · 도로명 주소(우편번호 검색) · 상세 주소 → [이 주소로 주문]. */
@Composable
internal fun AddressEditContent(onBack: () -> Unit, error: String?, onSubmit: (String, String, String) -> Unit) {
    var zonecode by remember { mutableStateOf("") }
    var road by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("새 배송지", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp + BcSpace.sm.dp, vertical = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            Text("배달받을 주소를 알려 주세요", style = BcType.title20, color = BcColor.Navy)
            BcFilledField(zonecode, { zonecode = it }, label = "우편번호", trailingText = "검색", trailingColor = BcColor.Primary, onTrailingClick = { searching = true })
            BcFilledField(road, { road = it }, label = "도로명 주소")
            BcFilledField(detail, { detail = it }, label = "상세 주소")
            NoticeCard("문 앞 배달로 진행해요", "동·호수 등 기사님이 확인할 수 있는 정보를 적어 주세요.", NoticeTone.Info)
            error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        }
        BottomActionBar { BcButton("이 주소로 주문", { onSubmit(zonecode, road, detail) }, Modifier.fillMaxWidth(), enabled = road.isNotBlank()) }
    }
    if (searching) {
        PostcodeSearchDialog(onSelected = { zonecode = it.zonecode; road = it.address; searching = false }, onDismiss = { searching = false })
    }
}

/** 주문 접수(시안 CheckoutPlaced): 초록 "주문이 접수됐어요 · 주문 번호", "토요일 문 앞 배달 · 결제 N원", [주문 상세 보기]. */
@Composable
internal fun CheckoutPlacedContent(orderId: Long, total: Int?, date: LocalDate?, onBack: () -> Unit, onDetail: () -> Unit) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("주문 접수", onBack)
        Column(
            Modifier.weight(1f).padding(horizontal = BcSpace.lg.dp + BcSpace.sm.dp, vertical = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
        ) {
            // TODO(명세 9장): 시안의 주문 번호 형식(BC-261219-1042)은 서버에 없다. 서버 주문 id 를 그대로 보여 준다.
            NoticeCard("주문이 접수됐어요", "주문 번호 $orderId", NoticeTone.Success)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.lg.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
            ) {
                Text("${date?.let { weekdayName(it) + " " }.orEmpty()}문 앞 배달", style = BcType.title20, color = BcColor.Navy)
                Text("선택한 시간에 맞춰 배달할게요.", style = BcType.body15Regular, color = BcColor.Text)
                total?.let { Text("결제 ${it.toWon()}", style = BcType.title18, color = BcColor.Primary) }
            }
            Text("장보기 진행은 주문 상세에서 확인할 수 있어요.", style = BcType.body14Regular, color = BcColor.Sub)
        }
        BottomActionBar { BcButton("주문 상세 보기", onDetail, Modifier.fillMaxWidth()) }
    }
}

private val previewItems = listOf(
    CartItemEntity(1, 1, "플레인 베이글 12입", 8_990, 1),
    CartItemEntity(2, 1, "무항생제 특란 30구", 9_490, 1),
    CartItemEntity(3, 1, "그릭요거트 1kg", 7_980, 1),
    CartItemEntity(4, 1, "우유 2.3L×2", 7_980, 1),
)
private val previewAddress = SavedAddress(1, "기본 배송지", "03925", "서울 마포구 월드컵북로 21", "302호", "민지 · 010-0000-4829", true)
private val previewNow = LocalDateTime.of(2026, 12, 19, 10, 0)

@Preview(showBackground = true, widthDp = 360, heightDp = 1000, name = "날짜·시간 선택 전")
@Composable
private fun CheckoutContentPreview() = BigCartTheme {
    CheckoutContent(
        CheckoutUiState(selectedAddress = previewAddress, address = previewAddress.full, items = previewItems, quote = QuoteResponse(26_460, 2_646, 3_500, 34_440)),
        {}, {}, {}, {}, now = previewNow,
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 1000, name = "16시 선택")
@Composable
private fun CheckoutSlotPreview() = BigCartTheme {
    val date = LocalDate.of(2026, 12, 19)
    CheckoutContent(
        CheckoutUiState(
            selectedAddress = previewAddress, address = previewAddress.full, items = previewItems,
            quote = QuoteResponse(26_460, 2_646, 3_500, 34_440), deliveryDate = date, checkoutSlot = checkoutSlots(date)[1],
        ),
        {}, {}, {}, {}, now = previewNow,
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900, name = "견적 불러오는 중")
@Composable
private fun CheckoutContentLoadingPreview() = BigCartTheme {
    CheckoutContent(CheckoutUiState(items = previewItems), {}, {}, {}, {}, now = previewNow)
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900, name = "배송 불가")
@Composable
private fun CheckoutContentOutOfRangePreview() = BigCartTheme {
    CheckoutContent(
        CheckoutUiState(
            address = "서울 중구 세종대로 110", items = previewItems, storeDistanceM = 236_000.0,
            quote = QuoteResponse(34_440, 3_500, 3_500, 41_440, deliveryAvailable = false, deliveryUnavailableReason = "선택한 매장에서 20km 이내만 배송할 수 있어요."),
        ),
        {}, {}, {}, {}, now = previewNow,
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "배송지 변경")
@Composable
private fun AddressListPreview() = BigCartTheme {
    AddressListContent(listOf(previewAddress, SavedAddress(2, "직장", "04048", "서울 마포구 독막로 18", "1202호")), {}, {}, {})
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "새 배송지")
@Composable
private fun AddressEditPreview() = BigCartTheme { AddressEditContent({}, null) { _, _, _ -> } }

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "주문 접수")
@Composable
private fun PlacedPreview() = BigCartTheme { CheckoutPlacedContent(1042, 34_440, LocalDate.of(2026, 12, 19), {}, {}) }
