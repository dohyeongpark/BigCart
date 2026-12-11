package com.bigcart.customer.ui.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.ai.harness.Candidate
import com.bigcart.ai.ui.AiShoppingScreen
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.ProductRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** AI 후보 → 로컬 장바구니. 담는 것까지만 하고, 금액은 장바구니·주문서에서 서버 quote 로 확인한다. */
@HiltViewModel
class AiCartViewModel @Inject constructor(
    private val cart: CartRepository,
    private val storeSelection: StoreSelection,
    products: ProductRepository,
) : ViewModel() {
    private val _storeName = MutableStateFlow("매장")
    val storeName = _storeName.asStateFlow()

    init {
        viewModelScope.launch {
            products.getStores().onSuccess { list ->
                list.firstOrNull { it.id == storeSelection.storeId.value }?.let { _storeName.value = it.name }
            }
        }
    }

    fun add(candidates: List<Candidate>, then: () -> Unit) = viewModelScope.launch {
        val storeId = storeSelection.storeId.value
        candidates.forEach { c -> cart.add(c.productId, storeId, c.name, c.unitPrice, c.quantity) }
        then()
    }
}

/** customer 쪽에서 ai 모듈 화면을 감싼다. 탭에서 열면 [onBack] 은 null. */
@Composable
fun AiShoppingRoute(onBack: (() -> Unit)?, onGoCart: () -> Unit, vm: AiCartViewModel = hiltViewModel()) {
    val storeName by vm.storeName.collectAsStateWithLifecycle()
    AiShoppingScreen(
        onAddToCart = { vm.add(it, onGoCart) },
        onBack = onBack,
        storeName = storeName,
    )
}
