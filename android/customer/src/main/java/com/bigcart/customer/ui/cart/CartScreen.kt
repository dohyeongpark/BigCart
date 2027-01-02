package com.bigcart.customer.ui.cart

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcColor
import com.bigcart.customer.ui.groupbuy.CartPurchaseTab
import com.bigcart.customer.ui.groupbuy.CartPurchaseTabs
import com.bigcart.customer.ui.groupbuy.SmallCartTab
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.ProductThumb
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.toWon
import com.bigcart.customer.data.CartSummary
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.quoted
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 장바구니 화면 상태. [selected] 는 장바구니에 실제로 있는 상품만 남긴 체크 목록이다. */
data class CartUiState(
    val storeName: String = "",
    val items: List<CartItemEntity> = emptyList(),
    val selected: Set<Long> = emptySet(),
    /** 체크한 상품의 서버 견적(itemsAmount). 앱은 더하지 않는다. */
    val summary: CartSummary = CartSummary(0, null),
) {
    val selectedItems: List<CartItemEntity> get() = items.filter { it.productId in selected }
    val selectedCount: Int get() = selectedItems.size
    val allSelected: Boolean get() = items.isNotEmpty() && selectedCount == items.size
}

@HiltViewModel
class CartViewModel @Inject constructor(
    private val cart: CartRepository,
    orders: OrderRepository,
    private val storeSelection: StoreSelection,
    private val products: ProductRepository,
) : ViewModel() {
    private val storeName = MutableStateFlow("")

    /** 체크한 상품만 서버 견적을 받는다. */
    private val selectedItems = combine(cart.items, cart.selected) { items, sel -> items.filter { it.productId in sel } }
    // 견적은 0.25초 늦게 오므로 빈 값으로 먼저 시작해 목록이 바로 보이게 한다.
    private val summary = selectedItems.quoted(orders) { storeSelection.storeId.value }.onStart { emit(CartSummary(0, null)) }

    val state = combine(storeName.asStateFlow(), cart.items, cart.selected, summary) { name, items, sel, sum ->
        val ids = items.map { it.productId }.toSet()
        CartUiState(name, items, sel intersect ids, sum)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CartUiState())

    init {
        viewModelScope.launch {
            products.getStores().onSuccess { stores ->
                storeName.value = stores.firstOrNull { it.id == storeSelection.storeId.value }?.name.orEmpty()
            }
        }
        selectAll()
    }

    /** 다른 기기에서 바꾼 것을 받아 온다. 화면은 로컬 장바구니를 먼저 보여 주고, 받으면 바뀐다. */
    fun sync() = cart.requestSync()

    fun setQuantity(id: Long, q: Int) = viewModelScope.launch { cart.setQuantity(id, q) }
    fun remove(id: Long) = viewModelScope.launch { cart.remove(id) }
    fun toggle(id: Long) = cart.toggleSelected(id)

    /** 다 체크돼 있으면 모두 풀고, 아니면(일부·없음) 모두 체크한다. */
    fun toggleAll() {
        val s = state.value
        cart.setSelected(if (s.allSelected) emptySet() else s.items.map { it.productId }.toSet())
    }

    /** 장바구니에 들어올 때 담긴 상품을 모두 고른다. */
    fun selectAll() = viewModelScope.launch {
        val ids = cart.items.first().map { it.productId }.toSet()
        if (ids.isNotEmpty()) cart.setSelected(ids)
    }

    fun removeSelected() = viewModelScope.launch { cart.removeSelected() }
}

/** 로그인한 회원의 장바구니. 체크한 상품만 주문서로 넘기고, 금액은 서버 견적 값만 표시한다. */
@Composable
fun CartScreen(
    onBack: () -> Unit,
    onCheckout: () -> Unit,
    onShop: () -> Unit,
    vm: CartViewModel = hiltViewModel(),
    /** 시안 12-21 CartPurchaseTab: 처음 열 탭(소분 구매에서 담고 오면 소액 구매). */
    initialTab: CartPurchaseTab = CartPurchaseTab.Regular,
    /** 소액 구매 [수량 변경] → 소분 구매 탭의 수량 선택. */
    onChangeSmallQuantity: (roomId: Long) -> Unit = {},
    /** 소액 구매 [N원 주문하기] → 소액 구매 주문서. */
    onSmallOrder: () -> Unit = {},
    /** 소액 구매 빈 상태 [소분 구매 둘러보기] → 소분 구매 탭. */
    onBrowseGroupBuy: () -> Unit = {},
) {
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.sync() // 재진입 때도 서버와 맞춘다
        vm.selectAll()
    }
    // 일반 구매 ↔ 소액 구매를 오가도 각 탭 내용(일반 장바구니 저장소, 소액 구매 저장소)은 그대로 남는다.
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    val tabs: @Composable () -> Unit = { CartPurchaseTabs(tab, { tab = it }) }
    if (tab == CartPurchaseTab.Small) {
        Column(Modifier.fillMaxSize().background(BcColor.Background)) {
            DetailTopAppBar("장바구니", onBack)
            tabs()
            SmallCartTab(onChangeQuantity = onChangeSmallQuantity, onOrder = onSmallOrder, onBrowse = onBrowseGroupBuy)
        }
        return
    }
    CartContent(
        s, onBack = onBack, onCheckout = onCheckout, onShop = onShop,
        onToggle = vm::toggle, onToggleAll = vm::toggleAll, onRemoveSelected = { vm.removeSelected() },
        onRemove = { vm.remove(it) }, onQuantity = { id, q -> vm.setQuantity(id, q) },
        tabs = tabs,
    )
}

@Composable
fun CartContent(
    s: CartUiState,
    onBack: () -> Unit,
    onCheckout: () -> Unit,
    onShop: () -> Unit,
    onToggle: (Long) -> Unit,
    onToggleAll: () -> Unit,
    onRemoveSelected: () -> Unit,
    onRemove: (Long) -> Unit,
    onQuantity: (Long, Int) -> Unit,
    initiallyExpanded: Boolean = false,
    /** 상단 바 아래 "일반 구매 | 소액 구매" 탭(없으면 탭 없이). */
    tabs: (@Composable () -> Unit)? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val hasSelection = s.selectedCount > 0
    // 고른 상품이 없으면 펼칠 목록도 없다.
    val showPanel = expanded && hasSelection

    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("장바구니", onBack)
        tabs?.invoke()
        HorizontalDivider(color = BcColor.Line)
        if (s.items.isEmpty()) {
            ContentState(BcIcons.cart, "장바구니가 비어 있어요", "AI 장보기나 홈에서 상품을 담아 보세요", "상품 보러 가기", onShop, Modifier.weight(1f))
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = BcSpace.lg.dp)) {
            item { StoreBar(s.storeName) }
            item { SelectAllRow(s, onToggleAll, onRemoveSelected) }
            items(s.items, key = { it.productId }) { item ->
                CartRow(item, item.productId in s.selected, onToggle, onRemove, onQuantity)
                HorizontalDivider(color = BcColor.Line)
            }
        }
        if (showPanel) {
            HorizontalDivider(color = BcColor.Line)
            SelectedPanel(s)
        }
        HorizontalDivider(color = BcColor.Line)
        CartBottomBar(s, showPanel, onToggleExpand = { if (hasSelection) expanded = !expanded }, onCheckout)
    }
}

/** 상단 매장·수령 방식 바. 수령 방식은 문 앞 배송 하나뿐이다. */
@Composable
private fun StoreBar(storeName: String) {
    Row(
        Modifier.fillMaxWidth().padding(top = BcSpace.md.dp)
            .clip(RoundedCornerShape(BcRadius.button.dp)).background(BcColor.InfoSurface)
            .padding(horizontal = BcSpace.md.dp, vertical = BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(storeName.ifEmpty { "매장" }, style = BcType.body14Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
        Text("문 앞 배송", style = BcType.caption12, color = BcColor.Sub)
    }
}

@Composable
private fun SelectAllRow(s: CartUiState, onToggleAll: () -> Unit, onRemoveSelected: () -> Unit) {
    val mark = when {
        s.allSelected -> CheckMark.Checked
        s.selectedCount > 0 -> CheckMark.Partial
        else -> CheckMark.Unchecked
    }
    Row(Modifier.fillMaxWidth().padding(vertical = BcSpace.sm.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(BcRadius.thumbnail.dp))
                .toggleable(value = s.allSelected, role = Role.Checkbox, onValueChange = { onToggleAll() })
                .padding(vertical = BcSpace.sm.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            CartCheckbox(mark)
            Text("전체 선택", style = BcType.body14Medium, color = BcColor.Text)
            Text("${s.selectedCount}/${s.items.size}", style = BcType.caption12, color = BcColor.Sub)
        }
        val canDelete = s.selectedCount > 0
        Text(
            "선택 삭제", style = BcType.body14Medium, color = if (canDelete) BcColor.Primary else BcColor.Sub,
            modifier = Modifier.clip(RoundedCornerShape(BcRadius.thumbnail.dp))
                .clickable(enabled = canDelete, onClick = onRemoveSelected)
                .padding(BcSpace.sm.dp),
        )
    }
}

@Composable
private fun CartRow(
    item: CartItemEntity,
    checked: Boolean,
    onToggle: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    onQuantity: (Long, Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = BcSpace.sm.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(BcSpace.xs.dp))
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle(item.productId) }),
            contentAlignment = Alignment.Center,
        ) { CartCheckbox(if (checked) CheckMark.Checked else CheckMark.Unchecked) }
        Row(
            Modifier.weight(1f).toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle(item.productId) }),
            horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        // 서버 imageUrl 사진, 없거나 실패하면 상품 아이콘.
        ProductThumb(ProductVisual.art(item.name), Modifier.size(76.dp), iconSize = 28, imageUrl = item.imageUrl)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    item.name, style = BcType.body15Medium, color = BcColor.Text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "${item.name} 삭제") { onRemove(item.productId) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(BcIcons.close, "${item.name} 삭제", tint = BcColor.Sub, modifier = Modifier.size(20.dp))
                }
            }
            // TODO(B-서버): 시안의 규격 줄("30구 · 1판")을 그릴 상품 옵션·규격 항목이 상품 API 에 없다. 생기면 이름 아래에 표시. TODO(명세 9장)
            Spacer(Modifier.height(BcSpace.sm.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // 담을 때 받은 단가(서버 상품 가격). 수량을 곱한 금액은 아래 "주문할 상품 확인"의 서버 견적으로 보여 준다.
                Text(item.price.toWon(), style = BcType.price, color = BcColor.Text, modifier = Modifier.weight(1f))
                QuantityBox(item.quantity, onMinus = { onQuantity(item.productId, item.quantity - 1) }, onPlus = { onQuantity(item.productId, item.quantity + 1) })
            }
        }
        }
    }
}

/** 시안의 수량 상자: 테두리 안에 − 수량 +. 1에서 빼면 장바구니에서 빠진다. */
@Composable
private fun QuantityBox(quantity: Int, onMinus: () -> Unit, onPlus: () -> Unit) {
    val shape = RoundedCornerShape(BcRadius.thumbnail.dp)
    Row(Modifier.border(1.dp, BcColor.Line, shape).clip(shape), verticalAlignment = Alignment.CenterVertically) {
        StepButton(Icons.Default.Remove, "빼기", BcColor.Sub, onMinus)
        Text("$quantity", style = BcType.body14Medium, color = BcColor.Text, modifier = Modifier.width(28.dp), textAlign = TextAlign.Center)
        StepButton(Icons.Default.Add, "더하기", BcColor.Primary, onPlus)
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(icon, description, tint = tint, modifier = Modifier.size(16.dp))
        }
    }
}

private enum class CheckMark { Unchecked, Partial, Checked }

/** 시안의 네모 체크: 선택 = Primary 채움 + 흰 체크, 일부 선택 = Primary 채움 + 흰 막대, 미선택 = 회색 테두리. */
@Composable
private fun CartCheckbox(mark: CheckMark) {
    val shape = RoundedCornerShape(BcSpace.xs.dp)
    val filled = mark != CheckMark.Unchecked
    Box(
        Modifier.size(20.dp).clip(shape)
            .background(if (filled) BcColor.Primary else BcColor.Background)
            .border(2.dp, if (filled) BcColor.Primary else BcColor.Disabled, shape),
        contentAlignment = Alignment.Center,
    ) {
        when (mark) {
            CheckMark.Checked -> Icon(BcIcons.check, null, tint = BcColor.OnPrimary, modifier = Modifier.size(16.dp))
            CheckMark.Partial -> Box(Modifier.width(12.dp).height(2.dp).background(BcColor.OnPrimary))
            CheckMark.Unchecked -> Unit
        }
    }
}

/** 펼친 "주문할 상품" 목록. 단가 × 수량은 글자로만 보여 주고 곱하지 않는다. */
@Composable
private fun SelectedPanel(s: CartUiState) {
    Column(Modifier.fillMaxWidth().background(BcColor.Background).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.lg.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("주문할 상품", style = BcType.title18, color = BcColor.Text, modifier = Modifier.weight(1f))
            Text("${s.selectedCount}개", style = BcType.caption12, color = BcColor.Sub)
        }
        Spacer(Modifier.height(BcSpace.md.dp))
        s.selectedItems.forEach { item ->
            Row(Modifier.fillMaxWidth().padding(vertical = BcSpace.xs.dp)) {
                Text(item.name, style = BcType.body14Regular, color = BcColor.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                val price = if (item.quantity > 1) "${item.price.toWon()} × ${item.quantity}" else item.price.toWon()
                Text(price, style = BcType.body14Medium, color = BcColor.Text)
            }
        }
        Spacer(Modifier.height(BcSpace.sm.dp))
        Text("수수료와 배송비는 주문서에서 확인할 수 있어요.", style = BcType.caption11, color = BcColor.Sub)
    }
}

@Composable
private fun CartBottomBar(s: CartUiState, expanded: Boolean, onToggleExpand: () -> Unit, onCheckout: () -> Unit) {
    val hasSelection = s.selectedCount > 0
    Column(Modifier.fillMaxWidth().background(BcColor.Background).navigationBarsPadding().padding(BcSpace.lg.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.thumbnail.dp))
                .clickable(enabled = hasSelection, onClick = onToggleExpand)
                .padding(vertical = BcSpace.xs.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("주문할 상품 확인", style = BcType.body14Medium, color = BcColor.Text)
                Text("${s.selectedCount}개 선택", style = BcType.caption11, color = BcColor.Sub)
            }
            val amount = when {
                !hasSelection -> 0.toWon()
                s.summary.amount != null -> s.summary.amount.toWon()
                // 견적을 받지 못했다. 이유는 아래 줄에 보여 준다.
                s.summary.error != null -> "—"
                else -> "계산 중…"
            }
            Text(amount, style = BcType.title20, color = if (hasSelection) BcColor.Text else BcColor.Sub)
            if (hasSelection) {
                Icon(
                    if (expanded) BcIcons.down else BcIcons.up,
                    if (expanded) "주문할 상품 접기" else "주문할 상품 펼치기",
                    tint = BcColor.Text, modifier = Modifier.padding(start = BcSpace.xs.dp).size(24.dp),
                )
            }
        }
        if (hasSelection) s.summary.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        Spacer(Modifier.height(BcSpace.md.dp))
        BcButton(
            if (hasSelection) "${s.selectedCount}개 상품 주문하기" else "상품을 선택해 주세요",
            // 한도를 넘은 동안에는 주문서로 넘기지 않는다(주문서의 견적도 같은 이유로 거절된다).
            onCheckout, Modifier.fillMaxWidth(), enabled = hasSelection && !s.summary.orderBlocked,
        )
    }
}

private val previewItems = listOf(
    CartItemEntity(2, 1, "무항생제 특란 30구", 9_490, 1),
    CartItemEntity(1, 1, "플레인 베이글 12입", 8_990, 1),
    CartItemEntity(3, 1, "그릭요거트 1kg", 7_980, 1),
    CartItemEntity(4, 1, "우유 2.3L×2", 7_980, 1),
)

@Composable
private fun CartPreview(
    selected: Set<Long>, amount: Int?, expanded: Boolean = false, items: List<CartItemEntity> = previewItems,
    error: String? = null, orderBlocked: Boolean = false,
) = BigCartTheme {
    CartContent(
        CartUiState("코스트코 대구점", items, selected, CartSummary(selected.size, amount, error = error, orderBlocked = orderBlocked)),
        {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, initiallyExpanded = expanded,
    )
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun CartNonePreview() = CartPreview(emptySet(), null)

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun CartPartialPreview() = CartPreview(setOf(2L), 9_490)

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun CartAllPreview() = CartPreview(setOf(1L, 2L, 3L, 4L), 34_440)

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun CartExpandedPreview() = CartPreview(setOf(1L, 2L, 3L, 4L), 34_440, expanded = true)

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun CartEmptyPreview() = CartPreview(emptySet(), null, items = emptyList())

/** 한도를 넘어 견적이 거절됐다: 금액 대신 이유를 보여 주고 주문 버튼을 막는다. 문구는 서버가 준 것이다. */
@Preview(showBackground = true, heightDp = 800)
@Composable
private fun CartOverLimitPreview() = CartPreview(
    setOf(1L, 2L, 3L, 4L), null, error = "한 번에 주문할 수 있는 상품 금액은 1,000만 원까지예요.", orderBlocked = true,
)

/** 연결이 끊겨 견적을 받지 못했다: 이유를 보여 주고 주문 버튼은 그대로 둔다(주문서에서 다시 받는다). */
@Preview(showBackground = true, heightDp = 800)
@Composable
private fun CartQuoteFailedPreview() = CartPreview(setOf(2L), null, error = "네트워크 연결을 확인해 주세요.")
