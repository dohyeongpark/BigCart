package com.bigcart.customer.ui.home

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcSearchBar
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.FloatingCartBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.ProductCardGrid
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.StoreTopAppBar
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.CartSummary
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.quoted
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.common.orderCountText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val stores: List<StoreDto> = emptyList(),
    val storeId: Long = 1,
    val query: String = "",
    val products: UiState<List<ProductDto>> = UiState.Loading,
) {
    val storeName: String get() = stores.firstOrNull { it.id == storeId }?.name ?: "매장 선택"
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val products: ProductRepository,
    private val storeSelection: StoreSelection,
    private val cart: CartRepository,
    orders: OrderRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState(storeId = storeSelection.storeId.value))
    val state = _state.asStateFlow()
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    val cartSummary = cart.items.quoted(orders) { storeSelection.storeId.value }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CartSummary(0, null))

    init {
        viewModelScope.launch {
            products.getStores().onSuccess { s -> _state.update { it.copy(stores = s) } }
            load()
        }
    }

    fun selectStore(id: Long) {
        storeSelection.select(id)
        _state.update { it.copy(storeId = id) }
        load()
    }

    fun onQuery(q: String) = _state.update { it.copy(query = q) }

    fun load() = viewModelScope.launch {
        _state.update { it.copy(products = UiState.Loading) }
        val s = _state.value
        products.getProducts(s.storeId, null, s.query.ifBlank { null }, 0)
            // "지금 많이 담는 상품": 서버가 준 누적 주문 수 순서로 보여 준다(표시 정렬).
            .onSuccess { page -> _state.update { it.copy(products = UiState.Success(page.content.sortedByDescending { p -> p.orderCount })) } }
            .onFailure { e -> _state.update { it.copy(products = UiState.Error(e.message ?: "상품을 불러오지 못했어요.")) } }
    }

    fun add(p: ProductDto) = viewModelScope.launch {
        cart.add(p.id, storeSelection.storeId.value, p.name, p.price)
        messages.tryEmit("${p.name}을(를) 담았어요")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onProduct: (Long) -> Unit,
    onCategory: (String) -> Unit,
    onAiShopping: () -> Unit,
    onNotifications: () -> Unit,
    onCart: () -> Unit,
    vm: HomeViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val cart by vm.cartSummary.collectAsStateWithLifecycle()
    var storeSheet by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
    }

    Box(Modifier.fillMaxSize().background(BcColor.Background)) {
        Column(Modifier.fillMaxSize()) {
            StoreTopAppBar(s.storeName, onStoreClick = { storeSheet = true }, onNotifications = onNotifications, hasUnread = true)
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(2) }) {
                    BcSearchBar(s.query, vm::onQuery, onSearch = { vm.load() })
                }
                item(span = { GridItemSpan(2) }) { AiBanner(onAiShopping) }
                item(span = { GridItemSpan(2) }) { CategoryRow(onCategory) }
                item(span = { GridItemSpan(2) }) {
                    SectionHeader("지금 많이 담는 상품", trailing = "전체보기 ›", onTrailing = { onCategory("") }, style = BcType.body15Medium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
                }
                when (val p = s.products) {
                    UiState.Loading -> item(span = { GridItemSpan(2) }) { LoadingBox(Modifier.height(200.dp)) }
                    is UiState.Error -> item(span = { GridItemSpan(2) }) {
                        ContentState("😥", "상품을 불러오지 못했어요", p.message, "다시 시도", { vm.load() }, Modifier.height(260.dp))
                    }
                    is UiState.Success -> if (p.data.isEmpty()) {
                        item(span = { GridItemSpan(2) }) { ContentState("🔍", "찾는 상품이 없어요", modifier = Modifier.height(240.dp)) }
                    } else {
                        items(p.data, key = { it.id }) { item ->
                            ProductCardGrid(
                                name = item.name,
                                priceText = item.price.toWon(),
                                orderCountText = orderCountText(item.orderCount),
                                emoji = ProductVisual.emoji(item.name, item.category),
                                thumbBackground = ProductVisual.background(item.id),
                                onClick = { onProduct(item.id) },
                                onAdd = { vm.add(item) },
                            )
                        }
                    }
                }
            }
        }
        if (cart.count > 0) {
            FloatingCartBar(
                count = cart.count,
                amountText = cart.amount?.toWon(),
                onClick = onCart,
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
            )
        }
    }

    if (storeSheet) {
        ModalBottomSheet(onDismissRequest = { storeSheet = false }, containerColor = BcColor.Background) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("매장 선택", style = BcType.title18, color = BcColor.Text, modifier = Modifier.padding(bottom = 8.dp))
                s.stores.forEach { store ->
                    val selected = store.id == s.storeId
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (selected) BcColor.InfoSurface else BcColor.Background)
                            .clickable { vm.selectStore(store.id); storeSheet = false }
                            .padding(16.dp),
                    ) {
                        Text(store.name, style = BcType.body15Medium, color = if (selected) BcColor.Primary else BcColor.Text)
                        Text(store.address, style = BcType.caption12, color = BcColor.Sub)
                    }
                }
            }
        }
    }
}

/** 기획서 홈 배너: 파랑→보라 그라데이션 "AI 장보기 · 말 한마디로 장바구니 완성". */
@Composable
private fun AiBanner(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(BcColor.Primary, BcColor.Purple)))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "AI 장보기", style = BcType.label12.copy(fontSize = 10.sp), color = BcColor.OnPrimary,
                modifier = Modifier.clip(CircleShape).background(BcColor.OnPrimary.copy(alpha = 0.22f)).padding(horizontal = 8.dp, vertical = 2.dp),
            )
            Text("말 한마디로 장바구니 완성", style = BcType.title18, color = BcColor.OnPrimary)
            Text("예산만 말하면 실제 매장 상품으로 골라줘요", style = BcType.caption11, color = BcColor.OnPrimary.copy(alpha = 0.85f))
        }
        Text("🛒", fontSize = 44.sp)
    }
}

@Composable
private fun CategoryRow(onCategory: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        ProductVisual.categories.forEachIndexed { i, (name, emoji) ->
            Column(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { onCategory(name) }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
            ) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(ProductVisual.background(i.toLong())),
                    contentAlignment = Alignment.Center,
                ) { Text(emoji, fontSize = 26.sp) }
                Text(name, style = BcType.caption11, color = BcColor.Text)
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}
