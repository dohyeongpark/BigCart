package com.bigcart.customer.ui.groupbuy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.network.dto.AddressRequest
import com.bigcart.customer.data.SavedAddress
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SmallCartItem
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.location.AddressLocator
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.repository.AddressRepository
import com.bigcart.customer.data.toSavedAddress
import com.bigcart.customer.ui.auth.userMessage
import com.bigcart.customer.ui.order.ADDRESS_NOT_FOUND
import com.bigcart.customer.ui.order.AddressCard
import com.bigcart.customer.ui.order.AddressEditContent
import com.bigcart.customer.ui.order.AddressListContent
import com.bigcart.customer.ui.order.CheckoutStep
import com.bigcart.customer.ui.order.NEW_ADDRESS_LABEL
import com.bigcart.customer.ui.order.ZONECODE_INVALID
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

/*
 * 장바구니 "소액 구매" 탭 → 소액 구매 주문서(피그마 docs/figma/update 10·11·17~19). 결제하면 소분 구매 탭의 참여 완료로 간다.
 * 금액은 서버가 준 값만 표시한다.
 */

@HiltViewModel
class SmallCartViewModel @Inject constructor(repo: GroupBuyRepository) : ViewModel() {
    /** 일반 구매 탭을 오가도 유지된다(저장소에 있음). */
    val item = repo.smallCart
}

/**
 * 장바구니의 "소액 구매" 탭 내용(상단 바·탭은 [com.bigcart.customer.ui.cart.CartScreen] 이 그린다).
 * 06_장바구니_소액구매_라면_1개 / SmallCartRamen2~8 / SmallCartBagel1~6 / 05_장바구니_소액구매_빈상태.
 */
@Composable
fun ColumnScope.SmallCartTab(
    onChangeQuantity: (roomId: Long) -> Unit,
    onOrder: () -> Unit,
    onBrowse: () -> Unit,
    vm: SmallCartViewModel = hiltViewModel(),
) {
    val item by vm.item.collectAsStateWithLifecycle()
    SmallCartBody(item, onChangeQuantity, onOrder, onBrowse)
}

@Composable
fun ColumnScope.SmallCartBody(
    item: SmallCartItem?,
    onChangeQuantity: (roomId: Long) -> Unit,
    onOrder: () -> Unit,
    onBrowse: () -> Unit,
) {
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
    ) {
        if (item == null) {
            SplitNotice("담은 소액 구매 상품이 없어요", "소분 구매에서 필요한 수량만 골라 담아 보세요.")
            BcButton("소분 구매 둘러보기", onBrowse, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
            return@Column
        }
        Text("집으로 배달", style = BcType.label14, color = BcColor.Primary)
        SplitCard {
            Text(item.room.store.name, style = BcType.body14Regular, color = BcColor.Sub)
            item.room.linesOf(item.quote).forEach { (product, line) ->
                Text(product.fullName, style = BcType.title20, color = BcColor.Navy)
                SplitLine("${line.unitPrice.toWon()} × ${line.quantity}개", line.amount.toWon())
            }
            BcButton("수량 변경", { onChangeQuantity(item.room.id) }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
        }
        SplitQuoteCard(item.quote)
    }
    if (item != null) BottomActionBar {
        BcButton("${item.quote.total.toWon()} 주문하기", onOrder, Modifier.fillMaxWidth())
    }
}

// ---------------- 소액 구매 주문서 ----------------

data class SmallCheckoutUiState(
    val item: SmallCartItem? = null,
    /** 주문서 안의 단계. 일반 주문서와 같은 배송지 화면을 쓴다(달력은 없다: 소분 주문은 방의 배송일에 온다). */
    val step: CheckoutStep = CheckoutStep.Form,
    /** 서버 배송지 목록. null 이면 아직 못 받았다. */
    val addresses: List<SavedAddress>? = null,
    val selected: SavedAddress? = null,
    val addressError: String? = null,
    val addressBusy: Boolean = false,
    /** 고른 배송지의 좌표와, 그 좌표로 받은 금액·배송 가능 여부. 둘 다 있어야 결제할 수 있다. */
    val point: LatLng? = null,
    val quote: SplitQuote? = null,
    val placing: Boolean = false,
    val placedOrderId: Long? = null,
    val error: String? = null,
)

@HiltViewModel
class SmallCheckoutViewModel @Inject constructor(
    private val repo: GroupBuyRepository,
    private val addresses: AddressRepository,
    private val locator: AddressLocator,
) : ViewModel() {
    private val _state = MutableStateFlow(SmallCheckoutUiState(item = repo.smallCart.value))
    val state = _state.asStateFlow()

    private var quoteJob: Job? = null

    init { loadAddresses() }

    fun loadAddresses() = viewModelScope.launch { reload() }

    /** 배송지 목록을 다시 받고, 고른 곳이 없으면 기본 배송지를 고른다. */
    private suspend fun reload() {
        _state.update { it.copy(addressError = null) }
        addresses.getAddresses()
            .onSuccess { list ->
                val saved = list.map { it.toSavedAddress() }
                _state.update { it.copy(addresses = saved, selected = it.selected?.let { old -> saved.firstOrNull { a -> a.id == old.id } ?: old }) }
                if (_state.value.selected == null) saved.firstOrNull { it.isDefault }?.let(::select)
            }
            .onFailure { e -> _state.update { it.copy(addressError = e.userMessage()) } }
    }

    fun openStep(step: CheckoutStep) = _state.update { it.copy(step = step, addressError = null) }

    /** 새 배송지 → 배송지 목록 → 주문서. */
    fun backStep() = openStep(if (_state.value.step == CheckoutStep.AddressEdit) CheckoutStep.AddressList else CheckoutStep.Form)

    fun choose(address: SavedAddress) {
        openStep(CheckoutStep.Form)
        select(address)
    }

    private fun select(address: SavedAddress) {
        _state.update { it.copy(selected = address) }
        requote()
    }

    /** 고른 배송지의 좌표를 찾아 금액과 배송 가능 여부를 받는다. 배송지를 또 바꾸면 앞의 것은 버린다. */
    fun requote() {
        val address = _state.value.selected ?: return
        val item = _state.value.item ?: return
        quoteJob?.cancel()
        _state.update { it.copy(point = null, quote = null, error = null) }
        quoteJob = viewModelScope.launch {
            val point = locator.locate(address.full)
            if (point == null) {
                _state.update { it.copy(error = ADDRESS_NOT_FOUND) }
                return@launch
            }
            repo.quote(item.room.id, item.quote.quantities, point)
                .onSuccess { q -> _state.update { it.copy(point = point, quote = q) } }
                .onFailure { e -> _state.update { it.copy(error = e.userMessage()) } }
        }
    }

    /** 새 배송지를 서버에 저장하고 그 주소로 주문한다. */
    fun addAndChoose(zonecode: String, roadAddress: String, detail: String, label: String) {
        val zone = zonecode.trim()
        if (zone.length != 5 || zone.any { it !in '0'..'9' }) { _state.update { it.copy(addressError = ZONECODE_INVALID) }; return }
        val request = AddressRequest(label.trim().ifEmpty { NEW_ADDRESS_LABEL }, zone, roadAddress.trim(), detail.trim().ifEmpty { null })
        // 저장하는 동안 뒤로 갔으면 저장만 하고 주문서의 주소는 바꾸지 않는다.
        changeAddresses { addresses.add(request).map { if (_state.value.step == CheckoutStep.AddressEdit) choose(it.toSavedAddress()) } }
    }

    fun setDefault(address: SavedAddress) = changeAddresses { addresses.setDefault(address.id) }

    /** 지운 배송지가 지금 고른 곳이면 비우고, 다시 받은 목록의 기본 배송지를 고르게 한다. */
    fun delete(address: SavedAddress) = changeAddresses {
        addresses.delete(address.id).onSuccess {
            if (_state.value.selected?.id == address.id) {
                quoteJob?.cancel()
                _state.update { it.copy(selected = null, point = null, quote = null, error = null) }
            }
        }
    }

    private fun changeAddresses(change: suspend () -> Result<Unit>) {
        if (_state.value.addressBusy) return
        _state.update { it.copy(addressBusy = true, addressError = null) }
        viewModelScope.launch {
            val failure = change().exceptionOrNull()
            // 실패해도 다시 읽는다(다른 기기에서 먼저 지운 배송지는 목록에서 없어진다).
            reload()
            _state.update { it.copy(addressBusy = false, addressError = failure?.userMessage() ?: it.addressError) }
        }
    }

    fun place() {
        val s = _state.value
        val address = s.selected ?: return
        val point = s.point ?: return
        if (s.placing || s.quote?.deliveryAvailable != true) return
        _state.update { it.copy(placing = true, error = null) }
        viewModelScope.launch {
            repo.placeSmallOrder(address.full, point)
                .onSuccess { id -> _state.update { it.copy(placing = false, placedOrderId = id) } }
                .onFailure { e -> _state.update { it.copy(placing = false, error = e.userMessage()) } }
        }
    }
}

/** 08_소액주문서 / SmallCheckoutBagel… 시안의 배송 시간 선택(09·10)은 넣지 않는다. 소분 주문은 배송일만 있다(2026-12-22 결정). */
@Composable
fun SmallCheckoutScreen(
    onBack: () -> Unit,
    /** 결제한 방. 소분 구매 탭에서 참여 완료를 연다. */
    onPlaced: (roomId: Long) -> Unit,
    vm: SmallCheckoutViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.placedOrderId) { if (s.placedOrderId != null) s.item?.let { onPlaced(it.room.id) } }
    BackHandler(enabled = s.step != CheckoutStep.Form) { vm.backStep() }
    when (s.step) {
        CheckoutStep.AddressList -> AddressListContent(
            s.addresses, onBack = vm::backStep, onChoose = vm::choose, onNew = { vm.openStep(CheckoutStep.AddressEdit) },
            error = s.addressError, busy = s.addressBusy, onRetry = { vm.loadAddresses() }, onSetDefault = vm::setDefault, onDelete = vm::delete,
        )
        CheckoutStep.AddressEdit -> AddressEditContent(onBack = vm::backStep, error = s.addressError, busy = s.addressBusy, onSubmit = vm::addAndChoose)
        CheckoutStep.Form, CheckoutStep.Calendar ->
            SmallCheckoutContent(s, onBack, vm::place, onChangeAddress = { vm.openStep(CheckoutStep.AddressList) }, onRetry = vm::requote)
    }
}

/** "12월 26일 (토)" */
private fun LocalDate.label() = format(DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN))

@Composable
fun SmallCheckoutContent(
    s: SmallCheckoutUiState,
    onBack: () -> Unit,
    onPay: () -> Unit,
    onChangeAddress: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("소액 구매 주문서", onBack)
        val item = s.item
        if (item == null) {
            ContentState(BcIcons.cart, "담은 소액 구매 상품이 없어요", "소분 구매에서 수량을 골라 담아 주세요", modifier = Modifier.weight(1f))
            return@Column
        }
        // 배송지로 다시 받은 금액이 오기 전에는 담을 때 받은 금액을 보여 준다.
        val quote = s.quote ?: item.quote
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            Text(listOfNotNull(item.room.deliveryDate?.label(), "집으로 배달").joinToString(" · "), style = BcType.body15Medium, color = BcColor.NeutralText)
            AddressCard(s.selected, address = "", onChangeAddress)
            if (s.addresses == null && s.addressError != null) Text(s.addressError, style = BcType.caption12, color = BcColor.ErrorText)
            if (!quote.deliveryAvailable) Text(
                quote.deliveryUnavailableReason ?: "선택한 매장에서 20km 이내만 배송할 수 있어요.",
                style = BcType.caption12, color = BcColor.ErrorText,
            )
            SplitCard {
                item.room.linesOf(quote).forEach { (product, line) ->
                    SplitLine(product.name, "${line.quantity}개")
                    SplitLine("소분 단가", line.unitPrice.toWon())
                }
            }
            SplitQuoteCard(quote)
            SplitNotice("수량이 다 모이면 주문을 접수해요", "모집이 끝날 때까지 다 모이지 않으면 자동으로 취소되고 전액 환불돼요.")
            s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        }
        BottomActionBar {
            when {
                s.selected == null -> SplitDisabledBar("배송지를 선택해 주세요")
                !quote.deliveryAvailable -> SplitDisabledBar("이 배송지로는 주문할 수 없어요")
                s.quote == null && s.error != null -> BcButton("다시 시도", onRetry, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
                else -> BcButton(
                    if (s.placing) "결제하는 중…" else "${quote.total.toWon()} 결제하기",
                    onPay, Modifier.fillMaxWidth(), enabled = !s.placing && s.quote != null,
                )
            }
        }
    }
}

// ---------------- 미리보기 ----------------

private val previewAddress = SavedAddress(1, "집", "41585", "대구 북구 예시로 24", "302호", isDefault = true)
private fun previewCart(room: SplitRoom, vararg quantities: Pair<Long, Int>) = SmallCartItem(room, FakeGroupBuyData.quote(room, mapOf(*quantities)))
private val previewItem get() = previewCart(FakeGroupBuyData.ramenRoom, FakeGroupBuyData.ramen.id to 1)
private val previewDuo get() = previewCart(FakeGroupBuyData.duoRoom, FakeGroupBuyData.ramen.id to 2, FakeGroupBuyData.yogurt.id to 1)

@Preview(showBackground = true, heightDp = 800, name = "소액 구매 · 상품 2종")
@Composable
private fun SmallCartDuoPreview() = BigCartTheme {
    Column(Modifier.fillMaxSize()) { SmallCartBody(previewDuo, {}, {}, {}) }
}

@Preview(showBackground = true, heightDp = 900, name = "소액 주문서 · 상품 2종")
@Composable
private fun SmallCheckoutDuoPreview() = BigCartTheme {
    SmallCheckoutContent(SmallCheckoutUiState(previewDuo, selected = previewAddress, quote = previewDuo.quote), {}, {})
}

@Preview(showBackground = true, heightDp = 700, name = "06 소액 구매 라면 1개")
@Composable
private fun SmallCartPreview() = BigCartTheme {
    Column(Modifier.fillMaxSize()) { SmallCartBody(previewItem, {}, {}, {}) }
}

@Preview(showBackground = true, heightDp = 500, name = "05 소액 구매 빈 상태")
@Composable
private fun SmallCartEmptyPreview() = BigCartTheme {
    Column(Modifier.fillMaxSize()) { SmallCartBody(null, {}, {}, {}) }
}

@Preview(showBackground = true, heightDp = 900, name = "08 소액 주문서")
@Composable
private fun SmallCheckoutPreview() = BigCartTheme {
    SmallCheckoutContent(SmallCheckoutUiState(previewItem, selected = previewAddress, quote = previewItem.quote), {}, {})
}

@Preview(showBackground = true, heightDp = 900, name = "소액 주문서 · 배송 불가")
@Composable
private fun SmallCheckoutOutOfRangePreview() = BigCartTheme {
    val far = previewItem.quote.copy(deliveryAvailable = false, deliveryUnavailableReason = "선택한 매장에서 20km 이내만 배송할 수 있어요.")
    SmallCheckoutContent(SmallCheckoutUiState(previewItem, selected = previewAddress, quote = far), {}, {})
}

@Preview(showBackground = true, heightDp = 900, name = "소액 주문서 · 배송지 없음")
@Composable
private fun SmallCheckoutNoAddressPreview() = BigCartTheme {
    SmallCheckoutContent(SmallCheckoutUiState(previewItem, addresses = emptyList()), {}, {})
}
