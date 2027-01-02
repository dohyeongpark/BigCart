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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import com.bigcart.core.designsystem.BcSearchBar
import com.bigcart.core.designsystem.CartIconButton
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.IconBox
import com.bigcart.core.designsystem.ProductCardGrid
import com.bigcart.core.designsystem.ProductCardList
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CART_FULL_MESSAGE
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CategoryUiState(
    /** 상위 탭. "" = 전체 */
    val category: String = "",
    /** 상위 탭 안의 하위 카테고리(DB product.category). null = 탭 전체 */
    val sub: String? = null,
    val products: UiState<List<ProductDto>> = UiState.Loading,
    val sort: ProductSort = ProductSort.Popular,
    val layout: ProductLayout = ProductLayout.List,
)

@HiltViewModel
class CategoryViewModel @Inject constructor(
    private val repo: ProductRepository,
    private val cart: CartRepository,
    private val storeSelection: StoreSelection,
) : ViewModel() {
    private val _state = MutableStateFlow(CategoryUiState())
    val state = _state.asStateFlow()

    /** 오른쪽 위 장바구니 버튼 배지(내 장바구니 수량 합). */
    val cartCount = cart.items.map { list -> list.sumOf { it.quantity } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    /** 장바구니에 담긴 상품 id. 담은 상품은 담기 버튼을 체크로 보여 준다. */
    val cartProductIds = cart.items.map { list -> list.filter { it.quantity > 0 }.map { it.productId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    fun select(category: String) {
        // 같은 탭을 다시 고르면(화면 재진입 포함) 고른 하위 카테고리와 목록을 그대로 둔다. 받는 중이면 그 요청을 기다린다.
        if (_state.value.category == category && loadJob != null && _state.value.products !is UiState.Error) return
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

    /** 정렬을 바꾸면 서버에 sort 를 붙여 다시 받는다(서버가 아직 무시해서 앱에서도 같은 기준으로 늘어놓는다). */
    fun selectSort(sort: ProductSort) {
        if (_state.value.sort == sort) return
        _state.update { it.copy(sort = sort) }
        load()
    }

    fun toggleLayout() = _state.update {
        it.copy(layout = if (it.layout == ProductLayout.List) ProductLayout.Grid else ProductLayout.List)
    }

    private var loadJob: Job? = null

    /** 20개 한 페이지가 아니라 마지막 페이지까지 모두 받아 보여 준다. 탭·정렬을 빨리 바꾸면 앞 요청은 취소한다. */
    private fun load() {
        val s = _state.value
        _state.update { it.copy(products = UiState.Loading) }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            repo.getAllProducts(storeSelection.storeId.value, (s.sub ?: s.category).ifBlank { null }, s.sort.apiValue)
                .onSuccess { list -> _state.update { it.copy(products = UiState.Success(s.sort.applyTo(list))) } }
                .onFailure { e -> _state.update { it.copy(products = UiState.Error(e.message ?: "오류")) } }
        }
    }

    fun add(p: ProductDto) = viewModelScope.launch {
        val added = cart.add(p.id, p.name, p.price, imageUrl = p.imageUrl)
        messages.tryEmit(if (added) "${p.name}을(를) 담았어요" else CART_FULL_MESSAGE)
    }
}

@Composable
fun CategoryScreen(
    initialCategory: String,
    onProduct: (Long) -> Unit,
    vm: CategoryViewModel = hiltViewModel(),
    onCart: () -> Unit = {},
    /** 검색 칸의 검색어. 다른 탭에 다녀와도 지운 검색어가 되살아나지 않게 탭을 가진 화면이 갖는다. */
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    /** 칩으로 고른 카테고리. 탭을 가진 화면이 기억했다가 돌아올 때 [initialCategory] 로 다시 준다. */
    onCategoryChange: (String) -> Unit = {},
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val cartCount by vm.cartCount.collectAsStateWithLifecycle()
    val cartProductIds by vm.cartProductIds.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(initialCategory) { vm.select(initialCategory) }
    val selectCategory: (String) -> Unit = { vm.select(it); onCategoryChange(it) }
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }

    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("상품 둘러보기", onBack = null, actions = { CartIconButton(cartCount, onCart) })
        // 시안 12-21 CategoryAll·CatalogSearchResult: 위쪽 검색 칸. 지금 고른 카테고리의 상품을 이름으로 거른다.
        BcSearchBar(
            query, onQueryChange, onSearch = {},
            Modifier.padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp), placeholder = "상품 이름을 검색해 보세요",
        )
        // 카테고리가 23개라 칩 줄은 가로 스크롤. 홈에서 고른 카테고리가 화면 밖이면 그 칩까지 스크롤해 둔다.
        val chipState = rememberLazyListState(initialFirstVisibleItemIndex = ProductVisual.categories.indexOfFirst { it.first == initialCategory }.coerceAtLeast(0))
        LaunchedEffect(s.category) {
            val i = ProductVisual.categories.indexOfFirst { it.first == s.category }
            chipState.scrollToItem(if (i < 0) 0 else i) // 0번은 "전체" 칩이라 i 번째면 바로 앞 칩부터 보인다
        }
        LazyRow(state = chipState, contentPadding = PaddingValues(horizontal = BcSpace.lg.dp), horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            item { BcChip("전체", selected = s.category.isBlank(), onClick = { selectCategory("") }) }
            items(ProductVisual.categories) { (name, _) ->
                BcChip(name, selected = s.category == name, onClick = { selectCategory(name) })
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
            } else if (query.isNotBlank() && p.data.none { it.name.contains(query.trim(), ignoreCase = true) }) {
                ContentState(BcIcons.search, "'${query.trim()}' 검색 결과가 없어요", "다른 이름으로 검색해 보세요")
            } else {
                val shown = if (query.isBlank()) p.data else p.data.filter { it.name.contains(query.trim(), ignoreCase = true) }
                ListToolbar(
                    count = shown.size, label = if (query.isBlank()) null else "'${query.trim()}' 검색 결과",
                    sort = s.sort, layout = s.layout,
                    onSort = vm::selectSort, onToggleLayout = vm::toggleLayout,
                )
                // 다른 탭에 다녀오면 스크롤 위치를 되살리되, 카테고리나 검색어가 바뀌었으면 맨 위부터 보여 준다.
                key(s.category, s.sub, query) {
                    when (s.layout) {
                        ProductLayout.List -> LazyColumn(
                            contentPadding = PaddingValues(start = BcSpace.lg.dp, end = BcSpace.lg.dp, bottom = BcSpace.lg.dp + com.bigcart.core.designsystem.LocalBottomNavInset.current),
                            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
                        ) {
                            items(shown, key = { it.id }) { item ->
                                ProductCardList(
                                    name = item.name, priceText = item.price.toWon(), orderCountText = orderCountText(item.orderCount),
                                    art = ProductVisual.art(item.name, item.category), imageUrl = item.imageUrl,
                                    onClick = { onProduct(item.id) }, onAdd = { vm.add(item) }, added = item.id in cartProductIds,
                                )
                            }
                        }
                        ProductLayout.Grid -> LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = BcSpace.lg.dp, end = BcSpace.lg.dp, bottom = BcSpace.lg.dp + com.bigcart.core.designsystem.LocalBottomNavInset.current),
                            horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
                            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
                        ) {
                            gridItems(shown, key = { it.id }) { item ->
                                ProductCardGrid(
                                    name = item.name, priceText = item.price.toWon(), orderCountText = orderCountText(item.orderCount),
                                    art = ProductVisual.art(item.name, item.category), imageUrl = item.imageUrl,
                                    onClick = { onProduct(item.id) }, onAdd = { vm.add(item) }, added = item.id in cartProductIds, thumbRatio = 1f,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 목록 위 줄: "상품 N개" · 정렬 드롭다운 · 카드/리스트 전환 버튼. */
@Composable
private fun ListToolbar(
    count: Int,
    /** 검색 중이면 "'베이글' 검색 결과", 아니면 null("N개 상품"). */
    label: String? = null,
    sort: ProductSort,
    layout: ProductLayout,
    onSort: (ProductSort) -> Unit,
    onToggleLayout: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = BcSpace.lg.dp, end = BcSpace.sm.dp, top = BcSpace.sm.dp, bottom = BcSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        Text(label ?: "${count}개 상품", style = BcType.label14, color = BcColor.Text, modifier = Modifier.weight(1f))
        var open by remember { mutableStateOf(false) }
        Box {
            Row(
                Modifier
                    .clip(RoundedCornerShape(BcRadius.button.dp))
                    .border(1.dp, BcColor.Line, RoundedCornerShape(BcRadius.button.dp))
                    .clickable(onClickLabel = "정렬 바꾸기") { open = true }
                    .padding(start = BcSpace.md.dp, end = BcSpace.sm.dp, top = BcSpace.xs.dp, bottom = BcSpace.xs.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
            ) {
                Text(sort.label, style = BcType.body14Medium, color = BcColor.Text)
                Icon(BcIcons.down, null, tint = BcColor.Sub, modifier = Modifier.size(16.dp))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = BcColor.Background) {
                ProductSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                option.label,
                                style = if (option == sort) BcType.body14Medium else BcType.body14Regular,
                                color = if (option == sort) BcColor.Primary else BcColor.Text,
                            )
                        },
                        trailingIcon = if (option == sort) {
                            { Icon(BcIcons.check, null, tint = BcColor.Primary, modifier = Modifier.size(16.dp)) }
                        } else null,
                        onClick = { open = false; onSort(option) },
                    )
                }
            }
        }
        // 지금 보기의 반대쪽 아이콘을 보여 준다: 리스트일 때 카드 아이콘, 카드일 때 리스트 아이콘.
        if (layout == ProductLayout.List) IconBox(BcIcons.gridView, "카드로 보기", onToggleLayout)
        else IconBox(BcIcons.listView, "리스트로 보기", onToggleLayout)
    }
}

/** 하위 카테고리 글자 탭: 고르면 Navy 굵은 글자 + 밑줄, 아니면 회색. */
@Composable
private fun SubTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(BcRadius.thumbnail.dp)).clickable(onClick = onClick).padding(vertical = BcSpace.xs.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = if (selected) BcType.body14Medium else BcType.body14Regular, color = if (selected) BcColor.Navy else BcColor.Sub)
        Spacer(Modifier.height(BcSpace.xs.dp))
        Box(Modifier.width(24.dp).height(2.dp).background(if (selected) BcColor.Navy else BcColor.Background))
    }
}
