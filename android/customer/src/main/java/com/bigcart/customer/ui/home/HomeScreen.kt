package com.bigcart.customer.ui.home

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSearchBar
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.FloatingCartBar
import com.bigcart.core.designsystem.bcGlassSource
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.ProductCardGrid
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.StoreTopAppBar
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.ProductSearchRule
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.CartSummary
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CART_FULL_MESSAGE
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.quoted
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.store.StoreSelectDialog
import com.bigcart.customer.ui.common.orderCountText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val stores: List<StoreDto> = emptyList(),
    val storeId: Long = 1,
    val query: String = "",
    val products: UiState<List<ProductDto>> = UiState.Loading,
    /** 안 읽은 알림이 있는지(서버 알림함의 read 값). 종 아이콘 빨간 점에 쓴다. */
    val hasUnread: Boolean = false,
) {
    val storeName: String get() = stores.firstOrNull { it.id == storeId }?.name ?: "매장 선택"
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val products: ProductRepository,
    private val storeSelection: StoreSelection,
    private val cart: CartRepository,
    orders: OrderRepository,
    private val members: MemberRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState(storeId = storeSelection.storeId.value))
    val state = _state.asStateFlow()
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    val cartSummary = cart.items.quoted(orders) { storeSelection.storeId.value }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CartSummary(0, null))
    /** 오른쪽 위 장바구니 배지. 금액 견적을 기다리지 않고 담은 수량을 바로 보여 준다. */
    val cartCount = cart.items.map { list -> list.sumOf { it.quantity } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    init {
        viewModelScope.launch {
            products.getStores().onSuccess { s -> _state.update { it.copy(stores = s) } }
            load()
        }
        refreshUnread()
        // 새 알림이 오면 종 아이콘 점도 다시 확인한다.
        viewModelScope.launch { FcmEventBus.events.collect { refreshUnread() } }
    }

    /** 알림함에 안 읽은 알림이 있으면 빨간 점. 실패하면 점을 끈다(없는 알림을 있다고 보이지 않게). */
    fun refreshUnread() = viewModelScope.launch {
        val unread = members.getNotifications().getOrNull()?.any { !it.read } ?: false
        _state.update { it.copy(hasUnread = unread) }
    }

    fun selectStore(id: Long) {
        storeSelection.select(id)
        _state.update { it.copy(storeId = id) }
        load()
    }

    /** 검색어는 서버 한도(50자)까지만 받는다. 넘겨 보내면 상품 목록이 INVALID_INPUT 으로 거절된다. */
    fun onQuery(q: String) = _state.update { it.copy(query = ProductSearchRule.clean(q)) }

    fun load() = viewModelScope.launch {
        _state.update { it.copy(products = UiState.Loading) }
        val s = _state.value
        products.getProducts(s.storeId, null, s.query.ifBlank { null }, 0)
            // "지금 많이 담는 상품": 서버가 준 누적 주문 수 순서로 보여 준다(표시 정렬).
            .onSuccess { page -> _state.update { it.copy(products = UiState.Success(page.content.sortedByDescending { p -> p.orderCount })) } }
            .onFailure { e -> _state.update { it.copy(products = UiState.Error(e.message ?: "상품을 불러오지 못했어요.")) } }
    }

    fun add(p: ProductDto) = viewModelScope.launch {
        val added = cart.add(p.id, p.name, p.price, imageUrl = p.imageUrl)
        messages.tryEmit(if (added) "${p.name}을(를) 담았어요" else CART_FULL_MESSAGE)
    }
}

@Composable
fun HomeScreen(
    onProduct: (Long) -> Unit,
    onCategory: (String) -> Unit,
    onAiShopping: () -> Unit,
    onNotifications: () -> Unit,
    onCart: () -> Unit,
    vm: HomeViewModel = hiltViewModel(),
    /** 시안 12-21 HomeSearchHome: 검색 칸을 누르면 상품 검색 화면을 연다. null 이면 이 자리에서 바로 검색(이전 동작). */
    onOpenSearch: (() -> Unit)? = null,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val cart by vm.cartSummary.collectAsStateWithLifecycle()
    val cartCount by vm.cartCount.collectAsStateWithLifecycle()
    var storeSheet by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
    }
    // 알림함을 보고 돌아오면(재진입) 빨간 점을 다시 계산한다.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        vm.refreshUnread()
        onPauseOrDispose { }
    }

    // 장바구니 바가 유리처럼 비출 뒤 화면(상품 목록).
    val glass = com.bigcart.core.designsystem.rememberBcBackdrop()
    Box(Modifier.fillMaxSize().background(BcColor.Background)) {
        Column(Modifier.fillMaxSize().bcGlassSource(glass).background(BcColor.Background)) {
            StoreTopAppBar(
                s.storeName, onStoreClick = { storeSheet = true }, onNotifications = onNotifications, hasUnread = s.hasUnread,
                cartCount = cartCount, onCart = onCart,
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = BcSpace.lg.dp, end = BcSpace.lg.dp, bottom = 96.dp + com.bigcart.core.designsystem.LocalBottomNavInset.current),
                horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(2) }) {
                    if (onOpenSearch != null) {
                        // 누르기만 받는 자리(입력은 상품 검색 화면에서). 위에 덮은 Box 가 터치를 먼저 받는다.
                        Box {
                            BcSearchBar("", {}, onSearch = {})
                            Box(Modifier.matchParentSize().clickable(onClickLabel = "상품 검색 열기", onClick = onOpenSearch))
                        }
                    } else {
                        BcSearchBar(s.query, vm::onQuery, onSearch = { vm.load() })
                    }
                }
                item(span = { GridItemSpan(2) }) { AiBanner(onAiShopping) }
                item(span = { GridItemSpan(2) }) { CategoryRow(onCategory) }
                item(span = { GridItemSpan(2) }) {
                    SectionHeader("지금 많이 담는 상품", trailing = s.storeName)
                }
                when (val p = s.products) {
                    UiState.Loading -> item(span = { GridItemSpan(2) }) { LoadingBox(Modifier.height(200.dp)) }
                    is UiState.Error -> item(span = { GridItemSpan(2) }) {
                        ContentState(BcIcons.warning, "상품을 불러오지 못했어요", p.message, "다시 시도", { vm.load() }, Modifier.height(260.dp))
                    }
                    is UiState.Success -> if (p.data.isEmpty()) {
                        item(span = { GridItemSpan(2) }) { ContentState(BcIcons.search, "찾는 상품이 없어요", "다른 검색어로 찾아볼까요?", modifier = Modifier.height(240.dp)) }
                    } else {
                        items(p.data, key = { it.id }) { item ->
                            // 피그마 ProductCard Grid 에는 담기 버튼이 없다. 담기는 상품 상세·카테고리 목록에서 한다.
                            ProductCardGrid(
                                name = item.name,
                                priceText = item.price.toWon(),
                                orderCountText = orderCountText(item.orderCount),
                                art = ProductVisual.art(item.name, item.category),
                                imageUrl = item.imageUrl,
                                onClick = { onProduct(item.id) },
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
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = com.bigcart.core.designsystem.LocalBottomNavInset.current).padding(BcSpace.lg.dp),
                backdrop = glass,
            )
        }
    }

    if (storeSheet) {
        StoreSelectDialog(
            onSelected = { id -> storeSheet = false; if (id != s.storeId) vm.selectStore(id) },
            onDismiss = { storeSheet = false },
        )
    }
}

/** 홈 AI 장보기 배너: 단색 파랑 + "AI 장보기" 알약 + 문구. 피그마의 흰 사각 별 아이콘은 쓰지 않는다. */
@Composable
private fun AiBanner(onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp))
            .background(BcColor.Primary)
            .clickable(onClick = onClick)
            .padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        Text(
            "AI 장보기", style = BcType.caption11, color = BcColor.OnPrimary,
            modifier = Modifier.clip(CircleShape).background(BcColor.OnPrimary.copy(alpha = 0.2f)).padding(horizontal = BcSpace.sm.dp, vertical = 2.dp),
        )
        Text("장보기, AI에게 추천받아봐요", style = BcType.title20.copy(fontSize = 24.sp, lineHeight = 32.sp), color = BcColor.OnPrimary)
        Text("예산에 맞춰 매장 상품을 골라줘요", style = BcType.caption12, color = BcColor.OnPrimary)
    }
}

/**
 * 피그마 홈 카테고리: 둥근 사각 파스텔 + 선 아이콘 한 줄. 서버 카테고리가 23개라 한 줄 가로 스크롤로 두고,
 * 마지막 칸이 반쯤 걸쳐 보이게 해서 옆으로 더 있다는 걸 알려 준다.
 */
@Composable
private fun CategoryRow(onCategory: (String) -> Unit) {
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
        items(ProductVisual.categories, key = { it.first }) { (name, art) ->
            Column(
                Modifier.width(64.dp).clip(RoundedCornerShape(BcRadius.thumbnail.dp)).clickable { onCategory(name) }.padding(BcSpace.xs.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
            ) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(art.background),
                    contentAlignment = Alignment.Center,
                ) { Icon(art.icon, null, tint = BcColor.Navy, modifier = Modifier.size(24.dp)) }
                Text(name, style = BcType.caption11, color = BcColor.Text)
            }
        }
    }
}