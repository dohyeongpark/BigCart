package com.bigcart.customer.ui.category

import androidx.compose.foundation.layout.padding
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BcRadius
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcChip
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.CartIconButton
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.ProductCardList
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.ProductRepository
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

data class CategoryUiState(
    /** 상위 탭. "" = 전체 */
    val category: String = "",
    /** 상위 탭 안의 하위 카테고리(DB product.category). null = 탭 전체 */
    val sub: String? = null,
    val products: UiState<List<ProductDto>> = UiState.Loading,
)

@HiltViewModel
class CategoryViewModel @Inject constructor(
    private val repo: ProductRepository,
    private val cart: CartRepository,
    private val storeSelection: StoreSelection,
) : ViewModel() {
    private val _state = MutableStateFlow(CategoryUiState())
    val state = _state.asStateFlow()

    /** 오른쪽 위 장바구니 버튼 배지(로컬 Room 수량 합). */
    val cartCount = cart.items.map { list -> list.sumOf { it.quantity } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    fun select(category: String) {
        // 같은 탭을 다시 고르면(화면 재진입 포함) 고른 하위 카테고리와 목록을 그대로 둔다.
        if (_state.value.category == category && _state.value.products !is UiState.Error && _state.value.products !is UiState.Loading) return
        _state.update { it.copy(category = category, sub = null) }
        load()
    }

    /** 상위 탭 안의 하위 카테고리 칩. null 이면 탭 전체. */
    fun selectSub(sub: String?) {
        if (_state.value.sub == sub && _state.value.products is UiState.Success) return
        _state.update { it.copy(sub = sub) }
        load()
    }

    fun retry() = load()

    private fun load() {
        val s = _state.value
        _state.update { it.copy(products = UiState.Loading) }
        viewModelScope.launch {
            repo.getProducts(storeSelection.storeId.value, (s.sub ?: s.category).ifBlank { null }, null, 0)
                .onSuccess { page -> _state.update { it.copy(products = UiState.Success(page.content)) } }
                .onFailure { e -> _state.update { it.copy(products = UiState.Error(e.message ?: "오류")) } }
        }
    }

    fun add(p: ProductDto) = viewModelScope.launch {
        cart.add(p.id, storeSelection.storeId.value, p.name, p.price, imageUrl = p.imageUrl)
        messages.tryEmit("${p.name}을(를) 담았어요")
    }
}

@Composable
fun CategoryScreen(
    initialCategory: String,
    onProduct: (Long) -> Unit,
    vm: CategoryViewModel = hiltViewModel(),
    onCart: () -> Unit = {},
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val cartCount by vm.cartCount.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(initialCategory) { vm.select(initialCategory) }
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }

    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("카테고리", onBack = null, actions = { CartIconButton(cartCount, onCart) })
        // 카테고리가 23개라 칩 줄은 가로 스크롤. 홈에서 고른 카테고리가 화면 밖이면 그 칩까지 스크롤해 둔다.
        val chipState = rememberLazyListState(initialFirstVisibleItemIndex = ProductVisual.categories.indexOfFirst { it.first == initialCategory }.coerceAtLeast(0))
        LaunchedEffect(s.category) {
            val i = ProductVisual.categories.indexOfFirst { it.first == s.category }
            chipState.scrollToItem(if (i < 0) 0 else i) // 0번은 "전체" 칩이라 i 번째면 바로 앞 칩부터 보인다
        }
        LazyRow(state = chipState, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            item { BcChip("전체", selected = s.category.isBlank(), onClick = { vm.select("") }) }
            items(ProductVisual.categories) { (name, _) ->
                BcChip(name, selected = s.category == name, onClick = { vm.select(name) })
            }
        }
        // 상위 탭에 하위 카테고리가 2개 이상이면(예: 채소·과일 → 채소, 과일) 글자 탭으로 한 번 더 거른다.
        val subs = if (s.category.isBlank()) emptyList() else ProductVisual.subcategoriesOf(s.category)
        if (subs.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = BcSpace.lg.dp, vertical = BcSpace.xs.dp),
                horizontalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
            ) {
                item { SubTab("전체", s.sub == null) { vm.selectSub(null) } }
                items(subs) { sub -> SubTab(sub, s.sub == sub) { vm.selectSub(sub) } }
            }
        }
        when (val p = s.products) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "상품을 불러오지 못했어요", p.message, "다시 시도", vm::retry)
            is UiState.Success -> if (p.data.isEmpty()) {
                ContentState(BcIcons.inventory, "이 카테고리에는 아직 상품이 없어요")
            } else {
                LazyColumn(contentPadding = PaddingValues(BcSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                    items(p.data, key = { it.id }) { item ->
                        ProductCardList(
                            name = item.name, priceText = item.price.toWon(), orderCountText = orderCountText(item.orderCount),
                            art = ProductVisual.art(item.name, item.category), imageUrl = item.imageUrl,
                            onClick = { onProduct(item.id) }, onAdd = { vm.add(item) },
                        )
                    }
                }
            }
        }
    }
}

/** 하위 카테고리 글자 탭: 고르면 Navy 굵은 글자 + 밑줄, 아니면 회색. */
@Composable
private fun SubTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(BcRadius.thumbnail.dp)).clickable(onClick = onClick).padding(vertical = BcSpace.xs.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = if (selected) BcType.body14Medium else BcType.body14Regular, color = if (selected) BcColor.Navy else BcColor.Sub)
        Spacer(Modifier.height(BcSpace.xs.dp))
        Box(Modifier.width(24.dp).height(2.dp).background(if (selected) BcColor.Navy else BcColor.Background))
    }
}
