package com.bigcart.customer.data

import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.repository.OrderRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest

/**
 * 장바구니 요약. amount 는 서버 견적(itemsAmount) 값이며 앱이 더하지 않는다.
 *
 * @param error 견적을 받지 못한 이유. 한도를 넘었으면 무엇이 얼마를 넘었는지 서버가 준 문구다
 * @param orderBlocked 한 번에 주문할 수 있는 한도(가짓수·상품 금액)를 넘어, 상품을 줄이기 전에는 주문할 수 없다
 */
data class CartSummary(
    val count: Int,
    val amount: Int?,
    val updating: Boolean = false,
    val error: String? = null,
    val orderBlocked: Boolean = false,
)

/** 견적을 받지 못했을 때 화면에 보여 줄 이유. */
internal fun quoteErrorMessage(e: Throwable): String = (e as? ApiException)?.displayMessage ?: "금액을 불러오지 못했어요."

/**
 * 장바구니가 바뀔 때마다 서버 견적을 받아 금액을 표시한다(앱은 금액을 계산하지 않는다).
 * 견적을 받지 못하면 amount 는 null 이고 error 에 이유가 담긴다.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
fun Flow<List<CartItemEntity>>.quoted(orders: OrderRepository, storeId: () -> Long): Flow<CartSummary> =
    debounce(250).mapLatest { items ->
        if (items.isEmpty()) return@mapLatest CartSummary(0, null)
        val quote = orders.quote(QuoteRequest(storeId(), items.map { OrderItemRequest(it.productId, it.quantity) }))
        val failure = quote.exceptionOrNull()
        CartSummary(
            items.sumOf { it.quantity }, quote.getOrNull()?.itemsAmount,
            error = failure?.let(::quoteErrorMessage),
            orderBlocked = (failure as? ApiException)?.code?.isOrderLimit == true,
        )
    }
