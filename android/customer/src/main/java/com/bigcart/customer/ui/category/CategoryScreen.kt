package com.bigcart.customer.ui.category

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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CategoryUiState(
    /** "" = 전체 */
    val category: String = "",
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
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    fun select(category: String) {
        if (_state.value.category == category && _state.value.products is UiState.Success) return
        _state.update { it.copy(category = category, products = UiState.Loading) }
        viewModelScope.launch {
            repo.getProducts(storeSelection.storeId.value, category.ifBlank { null }, null, 0)
                .onSuccess { page -> _state.update { it.copy(products = UiState.Success(page.content)) } }
                .onFailure { e -> _state.update { it.copy(products = UiState.Error(e.message ?: "오류")) } }
        }
    }

    fun add(p: ProductDto) = viewModelScope.launch {
        cart.add(p.id, storeSelection.storeId.value, p.name, p.price)
        messages.tryEmit("${p.name}을(를) 담았어요")
    }
}

@Composable
fun CategoryScreen(initialCategory: String, onProduct: (Long) -> Unit, vm: CategoryViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(initialCategory) { vm.select(initialCategory) }
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }

    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("카테고리", onBack = null)
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            item { BcChip("전체", selected = s.category.isBlank(), onClick = { vm.select("") }) }
            items(ProductVisual.categories) { (name, _) ->
                BcChip(name, selected = s.category == name, onClick = { vm.select(name) })
            }
        }
        when (val p = s.products) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "상품을 불러오지 못했어요", p.message, "다시 시도", { vm.select(s.category) })
            is UiState.Success -> if (p.data.isEmpty()) {
                ContentState(BcIcons.inventory, "이 카테고리에는 아직 상품이 없어요")
            } else {
                LazyColumn(contentPadding = PaddingValues(BcSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                    items(p.data, key = { it.id }) { item ->
                        ProductCardList(
                            name = item.name, priceText = item.price.toWon(), orderCountText = orderCountText(item.orderCount),
                            art = ProductVisual.art(item.name, item.category),
                            onClick = { onProduct(item.id) }, onAdd = { vm.add(item) },
                        )
                    }
                }
            }
        }
    }
}
