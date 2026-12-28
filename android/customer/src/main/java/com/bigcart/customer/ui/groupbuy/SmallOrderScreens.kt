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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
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
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SmallCartItem
import com.bigcart.customer.data.SavedAddress
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.location.AddressLocator
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.repository.AddressRepository
import com.bigcart.customer.ui.auth.userMessage
import com.bigcart.customer.ui.order.ADDRESS_NOT_FOUND
import com.bigcart.customer.ui.order.AddressEditContent
import com.bigcart.customer.ui.order.AddressListContent
import com.bigcart.customer.ui.order.AddressPicker
import com.bigcart.customer.ui.order.AddressPickerState
import com.bigcart.customer.ui.order.CheckoutStep
import com.bigcart.customer.ui.order.checkoutDateLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
            item.room.linesOf(item.quote).forEachIndexed { i, (product, line) ->
                Text(product.fullName, style = BcType.title20, color = BcColor.Navy)
                if (i == 0) Text(item.room.store.name, style = BcType.body14Regular, color = BcColor.Sub)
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
    val address: AddressPickerState = AddressPickerState(),
    /** 고른 배송지의 좌표와, 그 좌표로 받은 서버 견적(20km 판정 포함). 받기 전에는 결제할 수 없다. */
    val point: LatLng? = null,
    val quote: SplitQuote? = null,
    val checking: Boolean = false,
    val error: String? = null,
    val placing: Boolean = false,
    val placedOrderId: Long? = null,
    /** 담아 둔 사이 방의 모집이 끝났다. 결제할 수 없어 방 상세로 보낸다. */
    val roomClosed: Boolean = false,
) {
    val canPay: Boolean get() = point != null && quote?.deliveryAvailable == true && !placing
}

@HiltViewModel
class SmallCheckoutViewModel @Inject constructor(
    private val repo: GroupBuyRepository,
    addresses: AddressRepository,
    private val locator: AddressLocator,
) : ViewModel() {
    val picker = AddressPicker(addresses, viewModelScope)
    private val _state = MutableStateFlow(SmallCheckoutUiState(item = repo.smallCart.value))
    val state = _state.asStateFlow()
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    private var checkJob: Job? = null

    init {
        picker.load()
        viewModelScope.launch { picker.state.collect { a -> _state.update { it.copy(address = a) } } }
        viewModelScope.launch { picker.state.map { it.selected?.full }.distinctUntilChanged().collect { check() } }
    }

    /** 고른 배송지의 좌표를 찾아 서버에 배송 가능 여부와 금액을 묻는다. 실패하면 [다시 시도]가 이것을 부른다. */
    fun check() {
        checkJob?.cancel()
        _state.update { it.copy(point = null, quote = null, error = null, checking = false) }
        val item = _state.value.item ?: return
        val address = picker.state.value.selected?.full ?: return
        _state.update { it.copy(checking = true) }
        checkJob = viewModelScope.launch {
            val point = locator.locate(address)
            if (point == null) {
                _state.update { it.copy(checking = false, error = ADDRESS_NOT_FOUND) }
                return@launch
            }
            repo.quote(item.room.id, item.quote.quantities, point)
                .onSuccess { q -> _state.update { it.copy(checking = false, point = point, quote = q) } }
                .onFailure { e -> if (!leftClosedRoom(item, e)) _state.update { it.copy(checking = false, error = e.userMessage()) } }
        }
    }

    /** 모집이 끝나서 실패했으면 방을 다시 받아 두고 [SmallCheckoutUiState.roomClosed] 를 켠다. */
    private suspend fun leftClosedRoom(item: SmallCartItem, e: Throwable): Boolean {
        if ((e as? ApiException)?.code != ApiErrorCode.SPLIT_ROOM_CLOSED) return false
        repo.room(item.room.id)
        _state.update { it.copy(checking = false, roomClosed = true) }
        return true
    }

    fun place() {
        val s = _state.value
        val item = s.item ?: return
        val address = s.address.selected?.full ?: return
        val point = s.point ?: return
        val quote = s.quote ?: return
        if (!s.canPay) return
        _state.update { it.copy(placing = true) }
        viewModelScope.launch {
            // 버튼을 누를 때 화면에 보이던 금액을 함께 보낸다. 서버가 계산한 금액과 다르면 ORDER_AMOUNT_CHANGED 로 거절된다.
            repo.placeSmallOrder(address, point, quote.total)
                .onSuccess { id -> _state.update { it.copy(placedOrderId = id) } }
                .onFailure { e ->
                    if (leftClosedRoom(item, e)) return@onFailure
                    messages.tryEmit(e.userMessage())
                    // 그사이 남은 수량이 줄었거나 금액이 바뀌었을 수 있어 다시 확인한다. 바뀐 금액을 보고 다시 눌러야 결제된다.
                    check()
                }
            _state.update { it.copy(placing = false) }
        }
    }
}

/** 08_소액주문서 / SmallCheckoutBagel… 시안의 배송 시간 선택(09·10)은 넣지 않는다. 소분 주문은 배송일만 있다(2026-12-22 결정). */
@Composable
fun SmallCheckoutScreen(
    onBack: () -> Unit,
    /** 결제한 방. 소분 구매 탭에서 참여 완료를 연다. */
    onPlaced: (roomId: Long) -> Unit,
    /** 모집이 끝난 방. 소분 구매 탭에서 방 상세를 연다. */
    onClosed: (roomId: Long) -> Unit,
    vm: SmallCheckoutViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }
    LaunchedEffect(s.placedOrderId) { if (s.placedOrderId != null) s.item?.let { onPlaced(it.room.id) } }
    LaunchedEffect(s.roomClosed) { if (s.roomClosed) s.item?.let { onClosed(it.room.id) } }
    val picker = vm.picker
    BackHandler(enabled = s.address.step != CheckoutStep.Form) { picker.back() }
    when (s.address.step) {
        CheckoutStep.AddressList -> AddressListContent(
            s.address.items, onBack = { picker.back() }, onChoose = { picker.choose(it) }, onNew = { picker.openNew() },
            error = s.address.error, busy = s.address.busy, onRetry = { picker.load() },
            onSetDefault = { picker.setDefault(it) }, onDelete = { picker.delete(it) },
        )
        CheckoutStep.AddressEdit -> AddressEditContent({ picker.back() }, s.address.editError, s.address.busy) { zone, road, detail, label -> picker.add(zone, road, detail, label) }
        else -> SmallCheckoutContent(s, onBack, vm::place, vm::check, onChangeAddress = { picker.open() })
    }
}

@Composable
fun SmallCheckoutContent(
    s: SmallCheckoutUiState,
    onBack: () -> Unit,
    onPay: () -> Unit,
    onRetry: () -> Unit = {},
    onChangeAddress: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("소액 구매 주문서", onBack)
        val item = s.item
        if (item == null) {
            ContentState(BcIcons.cart, "담은 소액 구매 상품이 없어요", "소분 구매에서 수량을 골라 담아 주세요", modifier = Modifier.weight(1f))
            return@Column
        }
        val quote = s.quote ?: item.quote
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            Text("${checkoutDateLabel(item.room.deliveryDate)} · 집으로 배달", style = BcType.body15Medium, color = BcColor.NeutralText)
            SplitCard {
                val address = s.address.selected
                Text("집으로 배달", style = BcType.title20, color = BcColor.Navy)
                Text(
                    address?.display ?: if (s.address.items == null && s.address.error == null) "배송지를 불러오는 중이에요" else "배송지를 선택해 주세요",
                    style = BcType.body15Regular, color = if (address == null) BcColor.Sub else BcColor.Text,
                )
                DeliveryCheckLine(s)
                if (s.error != null) BcButton("다시 확인", onRetry, Modifier.fillMaxWidth(), type = BcButtonType.Text)
                BcButton("배송지 변경", onChangeAddress, Modifier.fillMaxWidth(), type = BcButtonType.Secondary, enabled = !s.placing)
            }
            SplitCard {
                item.room.linesOf(quote).forEach { (product, line) ->
                    SplitLine(product.name, "${line.quantity}개")
                    SplitLine("소분 단가", line.unitPrice.toWon())
                }
            }
            SplitQuoteCard(quote)
        }
        BottomActionBar {
            BcButton(
                if (s.placing) "결제하는 중…" else "${quote.total.toWon()} 결제하기",
                onPay, Modifier.fillMaxWidth(), enabled = s.canPay,
            )
        }
    }
}

/** 배송 가능 여부 한 줄. 판정은 서버 값이다. */
@Composable
private fun DeliveryCheckLine(s: SmallCheckoutUiState) {
    val quote = s.quote
    val (text, color) = when {
        s.error != null -> s.error to BcColor.ErrorText
        s.checking -> "배송할 수 있는지 확인하고 있어요" to BcColor.Sub
        quote == null -> "매장에서 20km 이내만 배송할 수 있어요" to BcColor.Sub
        quote.deliveryAvailable -> "배송 가능" to BcColor.SuccessText
        else -> (quote.deliveryUnavailableReason ?: "매장에서 20km 이내만 배송할 수 있어요.") to BcColor.ErrorText
    }
    Text(text, style = BcType.caption12, color = color)
}

// ---------------- 미리보기 ----------------

private val previewItem get() = SmallCartItem(FakeGroupBuyData.ramenRoom, FakeGroupBuyData.quote(FakeGroupBuyData.ramenRoom, mapOf(9001L to 1)))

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

private val previewCheckout get() = SmallCheckoutUiState(
    previewItem,
    AddressPickerState(selected = SavedAddress(1, "집", "41500", "대구 북구 예시로 24", "302호", isDefault = true), items = emptyList()),
    LatLng(35.9, 128.6), previewItem.quote,
)

@Preview(showBackground = true, heightDp = 900, name = "08 소액 주문서")
@Composable
private fun SmallCheckoutPreview() = BigCartTheme { SmallCheckoutContent(previewCheckout, {}, {}) }

@Preview(showBackground = true, heightDp = 900, name = "소액 주문서 · 배송지 불러오는 중")
@Composable
private fun SmallCheckoutLoadingPreview() = BigCartTheme { SmallCheckoutContent(SmallCheckoutUiState(previewItem), {}, {}) }

@Preview(showBackground = true, heightDp = 900, name = "소액 주문서 · 배송 불가")
@Composable
private fun SmallCheckoutFarPreview() = BigCartTheme {
    val far = previewItem.quote.copy(deliveryAvailable = false, deliveryUnavailableReason = "선택한 매장에서 20km를 넘어 배송할 수 없어요.")
    SmallCheckoutContent(previewCheckout.copy(quote = far), {}, {})
}

@Preview(showBackground = true, heightDp = 900, name = "소액 주문서 · 오류")
@Composable
private fun SmallCheckoutErrorPreview() = BigCartTheme {
    SmallCheckoutContent(previewCheckout.copy(point = null, quote = null, error = ADDRESS_NOT_FOUND), {}, {})
}
