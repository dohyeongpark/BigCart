package com.bigcart.customer.ui.groupbuy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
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
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.toWon
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SmallCartItem
import com.bigcart.customer.data.groupbuy.SmallCheckoutInfo
import com.bigcart.customer.data.groupbuy.SplitTimeSlot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/*
 * 장바구니 "소액 구매" 탭 → 소액 구매 주문서 → 주문 접수(피그마 2026-12-21 11번, 12번 SmallOrderDone).
 * 금액은 저장소(나중엔 서버)가 준 값만 표시한다.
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
            NoticeCard("담은 소액 구매 상품이 없어요", "소분 구매에서 필요한 수량만 골라 담아 보세요.", NoticeTone.Info)
            BcButton("소분 구매 둘러보기", onBrowse, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
            return@Column
        }
        Text("집으로 배달", style = BcType.label14, color = BcColor.Primary)
        SplitCard {
            Text(item.room.mainProduct.fullName, style = BcType.title20, color = BcColor.Navy)
            Text(item.room.store.name, style = BcType.body14Regular, color = BcColor.Sub)
            SplitLine("${item.room.mainProduct.unitPrice.toWon()} × ${item.quote.quantity}개", item.quote.itemsAmount.toWon())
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
    val info: SmallCheckoutInfo? = null,
    val slotId: String? = null,
    val placing: Boolean = false,
    val placedOrderId: Long? = null,
    val error: String? = null,
)

@HiltViewModel
class SmallCheckoutViewModel @Inject constructor(private val repo: GroupBuyRepository) : ViewModel() {
    private val _state = MutableStateFlow(SmallCheckoutUiState(item = repo.smallCart.value))
    val state = _state.asStateFlow()
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    init { load() }

    fun load() = viewModelScope.launch {
        _state.update { it.copy(error = null) }
        repo.smallCheckoutInfo()
            .onSuccess { info -> _state.update { it.copy(info = info) } }
            .onFailure { e -> _state.update { it.copy(error = e.message ?: "주문서를 불러오지 못했어요.") } }
    }

    /** 마감 시간대는 고를 수 없다. */
    fun selectSlot(slot: SplitTimeSlot) {
        if (!slot.closed) _state.update { it.copy(slotId = slot.id) }
    }

    fun place() {
        val s = _state.value
        val slot = s.slotId ?: return
        if (s.placing) return
        _state.update { it.copy(placing = true) }
        viewModelScope.launch {
            repo.placeSmallOrder(slot)
                .onSuccess { id -> _state.update { it.copy(placedOrderId = id) } }
                .onFailure { e -> messages.tryEmit(e.message ?: "주문하지 못했어요.") }
            _state.update { it.copy(placing = false) }
        }
    }
}

/** 08_소액주문서_시간선택전 / 09_16시선택 / 10_18시선택 / SmallCheckoutBagel… */
@Composable
fun SmallCheckoutScreen(
    onBack: () -> Unit,
    onPlaced: (orderId: Long) -> Unit,
    vm: SmallCheckoutViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }
    LaunchedEffect(s.placedOrderId) { s.placedOrderId?.let(onPlaced) }
    SmallCheckoutContent(s, onBack, vm::selectSlot, vm::place, vm::load)
}

@Composable
fun SmallCheckoutContent(
    s: SmallCheckoutUiState,
    onBack: () -> Unit,
    onSlot: (SplitTimeSlot) -> Unit,
    onPay: () -> Unit,
    onRetry: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("소액 구매 주문서", onBack)
        val item = s.item
        val info = s.info
        when {
            item == null -> ContentState(BcIcons.cart, "담은 소액 구매 상품이 없어요", "소분 구매에서 수량을 골라 담아 주세요", modifier = Modifier.weight(1f))
            s.error != null -> ContentState(BcIcons.warning, "주문서를 불러오지 못했어요", s.error, "다시 시도", onRetry, Modifier.weight(1f))
            info == null -> LoadingBox()
            else -> {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
                ) {
                    Text("${info.dateLabel} · 집으로 배달", style = BcType.body15Medium, color = BcColor.NeutralText)
                    Text("배송 시간", style = BcType.title20, color = BcColor.Navy)
                    info.slots.forEach { slot -> SlotRow(slot, slot.id == s.slotId) { onSlot(slot) } }
                    SplitCard {
                        Text("집으로 배달", style = BcType.title20, color = BcColor.Navy)
                        Text(info.address, style = BcType.body15Regular, color = BcColor.Text)
                    }
                    SplitCard {
                        SplitLine(item.room.mainProduct.name, "${item.quote.quantity}개")
                        SplitLine("소분 단가", item.room.mainProduct.unitPrice.toWon())
                    }
                    SplitQuoteCard(item.quote)
                }
                BottomActionBar {
                    if (s.slotId == null) {
                        SplitDisabledBar("배송 시간을 선택해 주세요")
                    } else {
                        BcButton(
                            if (s.placing) "결제하는 중…" else "${item.quote.total.toWon()} 결제하기",
                            onPay, Modifier.fillMaxWidth(), enabled = !s.placing,
                        )
                    }
                }
            }
        }
    }
}

/** 시간대 한 줄. 고른 칸은 체크·파란 테두리, 마감은 회색 "· 마감". */
@Composable
private fun SlotRow(slot: SplitTimeSlot, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(BcRadius.card.dp)
    Text(
        when {
            slot.closed -> "${slot.label} · 마감"
            selected -> "✓ ${slot.label}"
            else -> slot.label
        },
        style = BcType.body15Medium,
        color = when {
            slot.closed -> BcColor.NeutralText
            selected -> BcColor.Primary
            else -> BcColor.Navy
        },
        modifier = Modifier.fillMaxWidth().clip(shape)
            .background(if (slot.closed) BcColor.Surface else if (selected) BcColor.InfoSurface else BcColor.Background)
            .border(1.dp, if (selected) BcColor.Primary else if (slot.closed) BcColor.Surface else BcColor.Line, shape)
            .clickable(enabled = !slot.closed, onClickLabel = "${slot.label} 고르기", onClick = onClick)
            .padding(BcSpace.lg.dp),
    )
}

// ---------------- 주문 접수 ----------------

/** 12번 SmallOrderDone: "소액 구매 주문을 접수했어요" → [소분 구매 돌아가기]. */
@Composable
fun SmallOrderDoneScreen(orderId: Long, onBack: () -> Unit, onBackToGroupBuy: () -> Unit) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("주문 접수", onBack)
        Column(
            Modifier.weight(1f).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            NoticeCard("소액 구매 주문을 접수했어요", "받는 곳은 주문 상세에서 확인해 주세요.", NoticeTone.Success)
            // TODO(B-서버): 소액 주문 상세 화면·API 가 없어 주문 번호만 보여 준다.
            Text("주문 번호 $orderId", style = BcType.caption12, color = BcColor.Sub)
        }
        BottomActionBar { BcButton("소분 구매 돌아가기", onBackToGroupBuy, Modifier.fillMaxWidth()) }
    }
}

// ---------------- 미리보기 ----------------

private val previewItem get() = SmallCartItem(FakeGroupBuyData.ramenRoom, FakeGroupBuyData.quote(FakeGroupBuyData.ramenRoom, 1))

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

@Preview(showBackground = true, heightDp = 900, name = "08 시간 선택 전")
@Composable
private fun SmallCheckoutPreview() = BigCartTheme {
    SmallCheckoutContent(SmallCheckoutUiState(previewItem, FakeGroupBuyData.checkoutInfo), {}, {}, {})
}

@Preview(showBackground = true, heightDp = 900, name = "09 16시 선택")
@Composable
private fun SmallCheckoutSelectedPreview() = BigCartTheme {
    val info = FakeGroupBuyData.checkoutInfo
    SmallCheckoutContent(SmallCheckoutUiState(previewItem, info, slotId = info.slots[1].id), {}, {}, {})
}

@Preview(showBackground = true, heightDp = 600, name = "주문 접수")
@Composable
private fun SmallOrderDonePreview() = BigCartTheme { SmallOrderDoneScreen(5_001, {}, {}) }
