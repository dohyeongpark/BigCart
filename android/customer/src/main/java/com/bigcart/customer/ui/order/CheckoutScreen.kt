package com.bigcart.customer.ui.order

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.bigcart.core.designsystem.ErrorBox
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.AddressRequest
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.customer.data.SavedAddress
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.toSavedAddress
import com.bigcart.customer.data.location.AddressLocator
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.location.distanceMeters
import com.bigcart.customer.data.location.formatDistance
import com.bigcart.customer.data.repository.AddressRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.auth.PostcodeSearchDialog
import com.bigcart.customer.ui.groupbuy.SplitConfirmDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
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
    /** (이전 시안) 배달 받을 30분 구간. 12-21 시안부터는 [deliveryDate]·[deliveryTime] 을 쓴다. */
    val deliverySlot: DeliverySlot? = null,
    /** (이전 시안) 시간 선택 시트에 보여 줄 날짜들. */
    val timeSheet: List<DeliveryDay>? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val createdOrderId: Long? = null,

    // ---- 12-21 시안 ----
    val step: CheckoutStep = CheckoutStep.Form,
    /** 고른 배송 날짜. null 이면 시간 칸·결제 버튼이 비활성화. */
    val deliveryDate: LocalDate? = null,
    /** 고른 희망 배송 시간. null 이면 결제 버튼 비활성화. */
    val deliveryTime: LocalTime? = null,
    /** 지금 고른 배송지(목록의 한 곳). 기본 배송지면 "기본 배송지" 표시. */
    val selectedAddress: SavedAddress? = null,
    /** 서버에 저장된 배송지. null 이면 아직 불러오지 못했다. */
    val savedAddresses: List<SavedAddress>? = null,
    /** 배송지 목록을 불러오거나 바꾸다 실패한 이유(배송지 변경 화면). */
    val addressError: String? = null,
    /** 배송지 추가·삭제·기본 지정 요청 중. 버튼을 막아 두 번 보내지 않는다. */
    val addressBusy: Boolean = false,
    /** 주문 접수 화면의 결제 금액·요일(주문 뒤 장바구니가 비어도 보이게 남겨 둔다). */
    val placedTotal: Int? = null,
    val placedDate: LocalDate? = null,
) {
    /** 날짜와 시간을 모두 골라야 결제할 수 있다. */
    val scheduleReady: Boolean get() = deliveryDate != null && deliveryTime != null
}

@HiltViewModel
class CheckoutViewModel @Inject constructor(
    private val cart: CartRepository,
    private val orders: OrderRepository,
    private val storeSelection: StoreSelection,
    private val locator: AddressLocator,
    private val products: ProductRepository,
    private val addresses: AddressRepository,
) : ViewModel() {
    /** 배달 시간은 기기 시간대와 상관없이 매장이 있는 한국 시간으로 센다. 테스트에서 바꾼다. */
    internal var clock: Clock = Clock.system(ZoneId.of("Asia/Seoul"))

    private val _state = MutableStateFlow(CheckoutUiState())
    val state = _state.asStateFlow()

    /**
     * 같은 주문이 두 번 만들어지지 않게 서버에 보내는 값(서버 clientOrderKey). 주문서를 열 때 만든다.
     * 응답을 못 받아 버튼을 다시 눌러도 같은 값을 보내고, 주문이 되면 버린다.
     */
    private var orderKey = UUID.randomUUID().toString()

    init {
        refreshQuote()
        loadAddresses()
    }

    fun now(): LocalDateTime = LocalDateTime.now(clock)

    fun setAddress(v: String) = _state.update { it.copy(address = v, error = null) }

    private var addressLoad: Job? = null

    /** 서버 배송지 목록. 아직 고른 주소가 없으면 기본 배송지를 고른다(시안). 좌표·20km 판정은 결제할 때 한다. */
    fun loadAddresses() {
        addressLoad?.cancel()
        addressLoad = viewModelScope.launch { reloadAddresses() }
    }

    private suspend fun reloadAddresses() {
        _state.update { it.copy(addressError = null) }
        addresses.getAddresses()
            .onSuccess { list -> _state.update { it.withAddresses(list.map { dto -> dto.toSavedAddress() }) } }
            .onFailure { e -> _state.update { it.copy(addressError = e.addressMessage()) } }
    }

    private fun CheckoutUiState.withAddresses(list: List<SavedAddress>): CheckoutUiState {
        // 고른 배송지는 최신 값(기본 표시)으로 바꾼다. 다른 기기에서 지웠어도 이 주문에는 그대로 쓴다.
        val next = copy(savedAddresses = list, selectedAddress = selectedAddress?.let { old -> list.firstOrNull { it.id == old.id } ?: old.copy(isDefault = false) })
        val default = list.firstOrNull { it.isDefault }
        return if (address.isBlank() && selectedAddress == null && default != null) next.copy(selectedAddress = default, address = default.full) else next
    }

    private fun Throwable.addressMessage() = (this as? ApiException)?.code?.message ?: "배송지를 처리하지 못했어요."

    fun openAddressSheet() {
        _state.update { it.copy(step = CheckoutStep.AddressList) }
        if (!_state.value.addressBusy) loadAddresses()
    }

    fun closeAddressSheet() = _state.update { it.copy(addressSheet = false, step = CheckoutStep.Form) }

    fun openStep(step: CheckoutStep) = _state.update { it.copy(step = step, error = null) }

    /** 주문서 안의 뒤로 가기: 새 배송지 → 배송지 목록, 목록·달력 → 주문서. */
    fun backStep() = _state.update {
        // 새 배송지 입력에서 난 오류를 주문서까지 가져가지 않는다.
        if (it.step == CheckoutStep.AddressEdit) it.copy(step = CheckoutStep.AddressList, error = null) else it.copy(step = CheckoutStep.Form)
    }

    /** 배송지 목록에서 "이 배송지로 주문": 그 주소로 바꾸고 날짜·시간을 다시 고르게 한다(시안 CheckoutAlternateAddress). */
    fun chooseAddress(item: SavedAddress) {
        _state.update { it.copy(selectedAddress = item, step = CheckoutStep.Form, deliveryDate = null, deliveryTime = null) }
        confirmAddress(item.full, _state.value.requestNote)
    }

    /**
     * 새 배송지 "이 주소로 주문": 서버에 저장하고 그 주소로 주문한다. 이미 저장한 주소면 더하지 않고 그것을 고른다.
     * [label] 은 배송지 이름. 비우면 "새 배송지"로 저장하고, 같은 주소라도 이름을 다르게 적었으면 새로 저장한다.
     */
    fun addAddressAndChoose(zonecode: String, roadAddress: String, detail: String, label: String = "") {
        val name = label.trim().take(ADDRESS_LABEL_MAX)
        val zone = zonecode.trim()
        val road = roadAddress.trim().take(ADDRESS_ROAD_MAX)
        val rest = detail.trim().take(ADDRESS_DETAIL_MAX)
        if (road.isEmpty()) { _state.update { it.copy(error = "도로명 주소를 입력해 주세요.") }; return }
        if (zone.length != 5 || zone.any { it !in '0'..'9' }) { _state.update { it.copy(error = ZONECODE_INVALID) }; return }
        if (_state.value.addressBusy) return
        val same = _state.value.savedAddresses.orEmpty().firstOrNull {
            it.zonecode == zone && it.roadAddress == road && it.detail == rest && (name.isEmpty() || it.label == name)
        }
        if (same != null) { chooseAddress(same); return }
        _state.update { it.copy(addressBusy = true, error = null) }
        viewModelScope.launch {
            addresses.add(AddressRequest(name.ifEmpty { NEW_ADDRESS_LABEL }, zone, road, rest.ifEmpty { null }))
                .onSuccess { added ->
                    _state.update { it.copy(addressBusy = false) }
                    // 저장하는 동안 뒤로 갔으면 저장만 하고 주문서의 주소는 바꾸지 않는다.
                    if (_state.value.step == CheckoutStep.AddressEdit) chooseAddress(added.toSavedAddress())
                    loadAddresses()
                }
                .onFailure { e ->
                    _state.update {
                        if (it.step == CheckoutStep.AddressEdit) it.copy(addressBusy = false, error = e.addressMessage())
                        else it.copy(addressBusy = false, addressError = e.addressMessage())
                    }
                }
        }
    }

    fun setDefaultAddress(item: SavedAddress) = changeAddresses { addresses.setDefault(item.id) }

    /** 지운 배송지가 지금 고른 주소면 새 기본 배송지로 바꾸고, 남은 배송지가 없으면 주소를 비운다. */
    fun deleteAddress(item: SavedAddress) = changeAddresses {
        addresses.delete(item.id).onSuccess {
            if (_state.value.selectedAddress?.id == item.id) {
                _state.update { it.copy(selectedAddress = null, address = "", storeDistanceM = null, deliveryDate = null, deliveryTime = null) }
                reloadAddresses()
                val next = _state.value.selectedAddress
                if (next != null) confirmAddress(next.full, _state.value.requestNote) else quoteWithoutAddress()
            }
        }
    }

    private fun changeAddresses(change: suspend () -> Result<Unit>) {
        if (_state.value.addressBusy) return
        addressLoad?.cancel()
        _state.update { it.copy(addressBusy = true, addressError = null) }
        viewModelScope.launch {
            val failure = change().exceptionOrNull()
            // 실패해도 다시 읽는다(다른 기기에서 먼저 지운 배송지는 목록에서 없어진다).
            reloadAddresses()
            _state.update { it.copy(addressBusy = false, addressError = failure?.addressMessage() ?: it.addressError) }
        }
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

    /** 달력에서 날짜 확정 → 주문서로 돌아간다. 고른 시간은 새 날짜에서도 고를 수 있으면 그대로 둔다. */
    fun selectDate(date: LocalDate) = _state.update {
        it.copy(deliveryDate = date, deliveryTime = it.deliveryTime?.takeIf { t -> !isTooSoon(date, t, now()) }, step = CheckoutStep.Form, error = null)
    }

    fun selectTime(time: LocalTime) {
        val date = _state.value.deliveryDate ?: return
        if (isTooSoon(date, time, now())) { _state.update { it.copy(error = DELIVERY_TIME_PASSED) }; return }
        _state.update { it.copy(deliveryTime = time, error = null) }
    }

    private fun List<CartItemEntity>.toRequest() = map { OrderItemRequest(it.productId, it.quantity) }

    /** 주소 없이 받는 첫 견적(상품 금액·수수료 표시용). 20km 판정은 주소를 정하거나 주문할 때 좌표를 넣어 다시 받는다. */
    fun refreshQuote() = viewModelScope.launch {
        val entities = cart.getForOrder()
        _state.update { it.copy(items = entities) }
        quoteWithoutAddress()
    }

    private suspend fun quoteWithoutAddress() {
        orders.quote(QuoteRequest(storeSelection.storeId.value, _state.value.items.toRequest()))
            .onSuccess { q -> _state.update { it.copy(quote = q, error = null) } }
            .onFailure { e -> _state.update { it.copy(error = (e as? ApiException)?.displayMessage ?: "견적을 불러오지 못했어요.") } }
    }

    /** 좌표를 넣은 견적. 실패하면 null 을 돌려주고 오류를 띄운다. */
    private suspend fun quoteFor(address: String, point: LatLng): QuoteResponse? {
        val storeId = storeSelection.storeId.value
        val distance = products.getStores().getOrNull()?.firstOrNull { it.id == storeId }
            ?.let { distanceMeters(LatLng(it.latitude, it.longitude), point) }
        return orders.quote(QuoteRequest(storeId, _state.value.items.toRequest(), address, point.latitude, point.longitude))
            .onSuccess { q -> _state.update { it.copy(quote = q, storeDistanceM = distance) } }
            .onFailure { e -> _state.update { it.copy(error = (e as? ApiException)?.displayMessage ?: "견적을 불러오지 못했어요.") } }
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
        val passed = s.deliveryDate != null && s.deliveryTime != null && isTooSoon(s.deliveryDate, s.deliveryTime, now())
        if (s.deliverySlot?.isSelectable(now()) == false || passed) {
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
            // 주문이 저장되면 주문한 상품이 기기 장바구니에서 바로 빠진다(서버 장바구니에서는 서버가 뺀다).
            val request = CreateOrderRequest(
                storeId = storeSelection.storeId.value, items = s.items.toRequest(),
                address = address, latitude = point.latitude, longitude = point.longitude,
                requestNote = s.requestNote.trim().ifEmpty { null },
                // 서버는 둘 다 있거나 둘 다 없어야 받는다. LocalTime.toString() 은 "14:00" 이다.
                deliveryDate = s.deliveryDate?.toString(), deliveryTime = s.deliveryTime?.toString(),
                // 버튼을 누를 때 화면에 보이던 금액. 방금 받은 견적과 다르면 서버가 ORDER_AMOUNT_CHANGED 로 거절한다.
                expectedAmount = s.quote?.totalAmount ?: quote.totalAmount,
                clientOrderKey = orderKey,
            )
            cart.placeOrder(s.items) { orders.createOrder(request) }.onSuccess { id ->
                orderKey = UUID.randomUUID().toString()
                _state.update { it.copy(loading = false, createdOrderId = id, placedTotal = quote.totalAmount, placedDate = it.deliveryDate) }
            }.onFailure { e ->
                val code = (e as? ApiException)?.code
                // 금액이 바뀌었으면 견적을 다시 받아 바뀐 금액을 보여 준다. 고객이 확인하고 다시 눌러야 주문된다.
                if (code == ApiErrorCode.ORDER_AMOUNT_CHANGED) quoteFor(address, point)
                _state.update {
                    it.copy(
                        loading = false, error = (e as? ApiException)?.displayMessage ?: "주문에 실패했어요.",
                        // 서버가 더는 쓸 수 없다고 한 시간은 선택을 풀어 다시 고르게 한다.
                        deliveryTime = if (code == ApiErrorCode.DELIVERY_SLOT_CLOSED) null else it.deliveryTime,
                    )
                }
            }
        }
    }
}

internal const val ADDRESS_NOT_FOUND = "주소를 찾지 못했어요. 도로명 주소로 다시 입력해 주세요."
internal const val ZONECODE_INVALID = "우편번호를 검색해서 주소를 골라 주세요."
internal const val NEW_ADDRESS_LABEL = "새 배송지"
/** 서버가 받는 배송지 이름 길이. */
internal const val ADDRESS_LABEL_MAX = 20
/** 서버가 받는 도로명 주소·상세 주소 길이(서버 AddressRequestDto). 칸에 그보다 길게 쓰지 못하게 한다. */
internal const val ADDRESS_ROAD_MAX = 150
internal const val ADDRESS_DETAIL_MAX = 100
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
            onSelectTime = vm::selectTime,
            now = vm.now(),
        )
        CheckoutStep.Calendar -> CheckoutCalendar(
            vm.now(), s.deliveryDate,
            onBack = vm::backStep, onSelect = vm::selectDate,
        )
        CheckoutStep.AddressList -> AddressListContent(
            s.savedAddresses, onBack = vm::backStep, onChoose = vm::chooseAddress,
            onNew = { vm.openStep(CheckoutStep.AddressEdit) },
            error = s.addressError, busy = s.addressBusy, onRetry = vm::loadAddresses,
            onSetDefault = vm::setDefaultAddress, onDelete = vm::deleteAddress,
        )
        CheckoutStep.AddressEdit -> AddressEditContent(onBack = vm::backStep, error = s.error, busy = s.addressBusy, onSubmit = vm::addAddressAndChoose)
    }
}

/**
 * 주문서 시안(2026-12-21): 배송 날짜 → 배송 시간(누르면 뜨는 팝업에서 선택) → 배송지(배송지 변경) → 결제 예정 금액
 * → 하단 "N원 결제하기"(날짜·시간 고르기 전에는 회색 안내).
 */
@Composable
internal fun CheckoutContent(
    s: CheckoutUiState,
    onBack: () -> Unit,
    onChangeAddress: () -> Unit,
    onOpenTime: () -> Unit,
    onPlaceOrder: () -> Unit,
    onSelectTime: (LocalTime) -> Unit = {},
    now: LocalDateTime = LocalDateTime.now(ZoneId.of("Asia/Seoul")),
) {
    val deliveryBlocked = s.quote?.deliveryAvailable == false
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("주문서", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = BcSpace.xl.dp, vertical = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            CheckoutSectionTitle("배송 날짜")
            CheckoutPickField(s.deliveryDate?.let(::checkoutDateLabel), "날짜를 선택해 주세요", onOpenTime)

            CheckoutSectionTitle("배송 시간")
            val date = s.deliveryDate
            var pickingTime by rememberSaveable { mutableStateOf(false) }
            CheckoutPickField(
                s.deliveryTime?.let(::deliveryTimeLabel), "시간을 선택해 주세요", { pickingTime = true },
                enabled = date != null, reason = if (date == null) "배송 날짜를 먼저 골라 주세요" else null,
            )
            if (pickingTime && date != null) {
                DeliveryTimeDialog(deliveryTimes(date, now), s.deliveryTime, onDismiss = { pickingTime = false }) {
                    pickingTime = false
                    onSelectTime(it)
                }
            }

            CheckoutSectionTitle("배송지")
            CheckoutPickField(
                (s.selectedAddress?.display ?: s.address).ifBlank { null },
                "배송지를 선택해 주세요",
                onChangeAddress,
            )
            DeliveryRangeLine(s.quote, s.storeDistanceM, hasAddress = s.address.isNotBlank())

            // 결제 예정 금액
            com.bigcart.core.designsystem.BcChoiceCard {
            Column(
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
                s.deliveryTime == null -> com.bigcart.customer.ui.groupbuy.SplitDisabledBar("배송 시간을 선택해 주세요")
                else -> BcButton(
                    q?.let { "${it.totalAmount.toWon()} 결제하기" } ?: "결제하기",
                    onPlaceOrder, Modifier.fillMaxWidth(), enabled = !s.loading && q != null && !deliveryBlocked,
                )
            }
        }
    }
}

/** 연파랑 배송지 카드: "배송지" (+ 기본 배송지), 주소, [배송지 변경]. */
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
        Text(item.name, style = BcType.body15Regular, color = BcColor.Text, modifier = Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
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

/**
 * 배송지 변경(시안 CheckoutAddressList): 저장된 배송지마다 [이 배송지로 주문], 아래 [새 배송지 입력].
 * 시안에 없는 [기본으로 지정]·[삭제]는 10개가 차면 지울 수 있어야 해서 더했다. [items] 가 null 이면 불러오는 중이거나 실패([error]).
 */
@Composable
internal fun AddressListContent(
    items: List<SavedAddress>?,
    onBack: () -> Unit,
    onChoose: (SavedAddress) -> Unit,
    onNew: () -> Unit,
    error: String? = null,
    busy: Boolean = false,
    onRetry: () -> Unit = {},
    onSetDefault: (SavedAddress) -> Unit = {},
    onDelete: (SavedAddress) -> Unit = {},
) {
    var deleting by remember { mutableStateOf<SavedAddress?>(null) }
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("배송지 변경", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.xl.dp, vertical = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
        ) {
            when {
                items == null && error != null -> ErrorBox(error, onRetry)
                items == null -> LoadingBox()
                items.isEmpty() -> Text("저장된 배송지가 없어요. 새 배송지를 입력해 주세요.", style = BcType.body15Regular, color = BcColor.Sub)
            }
            if (items != null && error != null) Text(error, style = BcType.caption12, color = BcColor.ErrorText)
            items?.forEach { item ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.lg.dp),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.label, style = BcType.title20, color = BcColor.Navy, modifier = Modifier.weight(1f))
                        if (item.isDefault) Text("기본 배송지", style = BcType.caption12, color = BcColor.Primary)
                    }
                    Text(item.display, style = BcType.body15Regular, color = BcColor.Text)
                    BcButton("이 배송지로 주문", { onChoose(item) }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary, enabled = !busy)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                        if (!item.isDefault) BcButton("기본으로 지정", { onSetDefault(item) }, Modifier.weight(1f), type = BcButtonType.Text, enabled = !busy)
                        BcButton("삭제", { deleting = item }, Modifier.weight(1f), type = BcButtonType.Text, enabled = !busy)
                    }
                }
            }
        }
        BottomActionBar { BcButton("새 배송지 입력", onNew, Modifier.fillMaxWidth(), enabled = !busy) }
    }
    deleting?.let { item ->
        SplitConfirmDialog("배송지를 삭제할까요?", item.display, "삭제하기", danger = true, { deleting = null }) { deleting = null; onDelete(item) }
    }
}

/** 새 배송지(시안 CheckoutAddressEdit): 배송지 이름(시안에 없어 더함, 선택) · 우편번호 · 도로명 주소(우편번호 검색) · 상세 주소 → [이 주소로 주문]. */
@Composable
internal fun AddressEditContent(onBack: () -> Unit, error: String?, busy: Boolean = false, onSubmit: (zonecode: String, roadAddress: String, detail: String, label: String) -> Unit) {
    var label by remember { mutableStateOf("") }
    var zonecode by remember { mutableStateOf("") }
    var road by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(BcColor.Background).imePadding()) {
        DetailTopAppBar("새 배송지", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.xl.dp, vertical = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            Text("배달받을 주소를 알려 주세요", style = BcType.title20, color = BcColor.Navy)
            BcFilledField(label, { label = it.take(ADDRESS_LABEL_MAX) }, label = "배송지 이름 (선택)", placeholder = "예: 집, 직장")
            BcFilledField(zonecode, { zonecode = it }, label = "우편번호", trailingText = "검색", trailingColor = BcColor.Primary, onTrailingClick = { searching = true })
            BcFilledField(road, { road = it.take(ADDRESS_ROAD_MAX) }, label = "도로명 주소")
            BcFilledField(detail, { detail = it.take(ADDRESS_DETAIL_MAX) }, label = "상세 주소")
            NoticeCard("문 앞 배달로 진행해요", "동·호수 등 기사님이 확인할 수 있는 정보를 적어 주세요.", NoticeTone.Info)
            error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        }
        BottomActionBar { BcButton(if (busy) "저장하는 중" else "이 주소로 주문", { onSubmit(zonecode, road, detail, label) }, Modifier.fillMaxWidth(), enabled = road.isNotBlank() && !busy) }
    }
    if (searching) {
        PostcodeSearchDialog(onSelected = { zonecode = it.zonecode; road = it.address.take(ADDRESS_ROAD_MAX); searching = false }, onDismiss = { searching = false })
    }
}

/** 주문 접수(시안 CheckoutPlaced): 초록 "주문이 접수됐어요 · 주문 번호", "토요일 문 앞 배달 · 결제 N원", [주문 상세 보기]. */
@Composable
internal fun CheckoutPlacedContent(orderId: Long, total: Int?, date: LocalDate?, onBack: () -> Unit, onDetail: () -> Unit) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("주문 접수", onBack)
        Column(
            Modifier.weight(1f).padding(horizontal = BcSpace.xl.dp, vertical = BcSpace.lg.dp),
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
private val previewAddress = SavedAddress(1, "집", "03925", "서울 마포구 월드컵북로 21", "302호", true)
private val previewNow = LocalDateTime.of(2026, 12, 19, 10, 0)

@Preview(showBackground = true, widthDp = 360, heightDp = 1000, name = "날짜·시간 선택 전")
@Composable
private fun CheckoutContentPreview() = BigCartTheme {
    CheckoutContent(
        CheckoutUiState(selectedAddress = previewAddress, address = previewAddress.full, items = previewItems, quote = QuoteResponse(26_460, 2_646, 3_500, 34_440)),
        {}, {}, {}, {}, now = previewNow,
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 1000, name = "14시 선택")
@Composable
private fun CheckoutTimePreview() = BigCartTheme {
    val date = LocalDate.of(2026, 12, 19)
    CheckoutContent(
        CheckoutUiState(
            selectedAddress = previewAddress, address = previewAddress.full, items = previewItems,
            quote = QuoteResponse(26_460, 2_646, 3_500, 34_440), deliveryDate = date, deliveryTime = LocalTime.of(14, 0),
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
private fun AddressEditPreview() = BigCartTheme { AddressEditContent({}, null) { _, _, _, _ -> } }

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "배송지 없음")
@Composable
private fun AddressListEmptyPreview() = BigCartTheme { AddressListContent(emptyList(), {}, {}, {}) }

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "배송지 불러오는 중")
@Composable
private fun AddressListLoadingPreview() = BigCartTheme { AddressListContent(null, {}, {}, {}) }

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "배송지 불러오기 실패")
@Composable
private fun AddressListErrorPreview() = BigCartTheme { AddressListContent(null, {}, {}, {}, error = "네트워크 연결을 확인해 주세요.") }

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "주문 접수")
@Composable
private fun PlacedPreview() = BigCartTheme { CheckoutPlacedContent(1042, 34_440, LocalDate.of(2026, 12, 19), {}, {}) }
