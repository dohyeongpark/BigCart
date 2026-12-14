package com.bigcart.customer.ui.ai

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * AI 후보 → 로컬 장바구니(Room cart_item). 담기 버튼을 누를 때마다 바로 반영한다.
 * 금액은 장바구니·주문서에서 서버 quote 로 확인한다(앱은 계산하지 않음).
 */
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

    /** 실패 안내(토스트). */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    fun add(c: Candidate) = viewModelScope.launch {
        runCatching { cart.add(c.productId, storeSelection.storeId.value, c.name, c.unitPrice, c.quantity) }
            .onSuccess { messages.tryEmit("${c.name}을(를) 장바구니에 담았어요") }
            .onFailure { messages.tryEmit("장바구니에 담지 못했어요.") }
    }

    /** 담기를 취소하면 AI 가 담은 수량만큼 뺀다(직접 더 담은 수량은 남긴다). */
    fun remove(c: Candidate) = viewModelScope.launch {
        runCatching { cart.decrease(c.productId, c.quantity) }
    }
}

/** customer 쪽에서 ai 모듈 화면을 감싼다. 탭에서 열면 [onBack] 은 null. */
@Composable
fun AiShoppingRoute(onBack: (() -> Unit)?, onGoCart: () -> Unit, vm: AiCartViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val storeName by vm.storeName.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    AiShoppingScreen(
        onCandidateAdded = vm::add,
        onCandidateRemoved = vm::remove,
        onGoCart = onGoCart,
        onBack = onBack,
        storeName = storeName,
    )
}
