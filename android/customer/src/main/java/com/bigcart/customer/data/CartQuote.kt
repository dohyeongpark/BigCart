package com.bigcart.customer.data

import com.bigcart.core.model.ReceiveType
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.repository.OrderRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest

/** 장바구니 요약. amount 는 서버 견적(itemsAmount) 값이며 앱이 더하지 않는다. */
data class CartSummary(val count: Int, val amount: Int?, val updating: Boolean = false)

/**
 * 장바구니가 바뀔 때마다 서버 견적을 받아 금액을 표시한다(앱은 금액을 계산하지 않는다).
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
fun Flow<List<CartItemEntity>>.quoted(orders: OrderRepository, storeId: () -> Long): Flow<CartSummary> =
    debounce(250).mapLatest { items ->
        if (items.isEmpty()) return@mapLatest CartSummary(0, null)
        val amount = orders.quote(
            QuoteRequest(storeId(), ReceiveType.PICKUP, items.map { OrderItemRequest(it.productId, it.quantity) }),
        ).getOrNull()?.itemsAmount
        CartSummary(items.sumOf { it.quantity }, amount)
    }
