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
import com.bigcart.ai.ui.CartLine
import com.bigcart.ai.ui.CartUi
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CART_FULL_MESSAGE
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.quoted
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * AI 후보 → 내 장바구니([CartRepository]). [모두 담기]/[선택한 것만 담기]를 누르면 바로 반영한다.
 * 이미 장바구니에 있는 상품은 수량을 더한다(CartRepository.add).
 * 금액은 장바구니·주문서에서 서버 quote 로 확인한다(앱은 계산하지 않음).
 */
@HiltViewModel
class AiCartViewModel @Inject constructor(
    private val cart: CartRepository,
    private val storeSelection: StoreSelection,
    products: ProductRepository,
    orders: OrderRepository,
) : ViewModel() {
    private val _storeName = MutableStateFlow("매장")
    val storeName = _storeName.asStateFlow()

    /** 하단 바·펼친 목록에 보여 줄 실제 장바구니. 상품은 바로 보여 주고, 금액은 서버 견적이 오면 채운다(오프라인이면 빈칸). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val cartUi = combine(cart.items, storeSelection.storeId, ::Pair)
        .transformLatest { (items, storeId) ->
            val shown = CartUi(items.map { CartLine(it.productId, it.name, it.price, it.quantity) })
            emit(shown.copy(updating = items.isNotEmpty()))
            // 여러 개를 이어서 담는 동안에는 견적을 부르지 않는다(바뀌면 여기서 취소된다).
            delay(250)
            if (items.isNotEmpty()) emit(shown.copy(amount = flowOf(items).quoted(orders) { storeId }.first().amount))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CartUi())

    init {
        viewModelScope.launch {
            products.getStores().onSuccess { list ->
                list.firstOrNull { it.id == storeSelection.storeId.value }?.let { _storeName.value = it.name }
            }
        }
    }

    /** 실패 안내(토스트). */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    fun addAll(list: List<Candidate>) = viewModelScope.launch {
        if (list.isEmpty()) return@launch
        runCatching {
            list.count { c -> cart.add(c.productId, c.name, c.unitPrice, c.quantity, imageUrl = c.imageUrl) }
        }
            .onSuccess { added ->
                // 장바구니가 가득 차면 새 상품은 담기지 않는다(이미 담긴 상품의 수량은 늘어난다).
                messages.tryEmit(
                    when (added) {
                        list.size -> "${list.size}개를 장바구니에 담았어요"
                        0 -> CART_FULL_MESSAGE
                        else -> "${added}개를 담았어요. $CART_FULL_MESSAGE"
                    },
                )
            }
            .onFailure { messages.tryEmit("장바구니에 담지 못했어요.") }
    }
}

/** customer 쪽에서 ai 모듈 화면을 감싼다. 탭에서 열면 [onBack] 은 null. */
@Composable
fun AiShoppingRoute(onBack: (() -> Unit)?, onGoCart: () -> Unit, vm: AiCartViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val storeName by vm.storeName.collectAsStateWithLifecycle()
    val cart by vm.cartUi.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    AiShoppingScreen(
        onAddToCart = { vm.addAll(it) },
        onGoCart = onGoCart,
        onBack = onBack,
        storeName = storeName,
        cart = cart,
    )
}
