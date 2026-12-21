package com.bigcart.customer.data

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import javax.inject.Inject

/** 재주문 결과. [unavailable] 은 지금은 팔지 않아 담지 못한 상품 수. */
data class ReorderResult(val added: Int, val unavailable: Int) {
    val message: String
        get() = when {
            added == 0 -> "지금은 살 수 없는 상품이라 담지 못했어요"
            unavailable > 0 -> "상품 ${added}개를 담았어요. ${unavailable}개는 지금 살 수 없어요"
            else -> "상품 ${added}개를 장바구니에 담았어요"
        }
}

/**
 * F22 재주문: 지난 주문 품목을 장바구니에 담는다. 이미 담긴 상품은 수량만 늘어난다([CartRepository.add]).
 * 이름·가격은 주문 때 값이 아니라 지금 서버 값으로 담는다. 상품을 읽다가 실패하면 아무것도 담지 않는다.
 */
class Reorder @Inject constructor(
    private val orders: OrderRepository,
    private val products: ProductRepository,
    private val cart: CartRepository,
    private val storeSelection: StoreSelection,
) {
    suspend operator fun invoke(orderId: Long): Result<ReorderResult> {
        val order = orders.getOrder(orderId).getOrElse { return Result.failure(it) }
        var unavailable = 0
        val found = order.items.mapNotNull { item ->
            val product = products.getProduct(item.productId).getOrElse { e ->
                if ((e as? ApiException)?.code != ApiErrorCode.NOT_FOUND) return Result.failure(e)
                unavailable++
                null
            }
            product?.let { it to item.quantity }
        }
        found.forEach { (p, quantity) -> cart.add(p.id, storeSelection.storeId.value, p.name, p.price, quantity) }
        return Result.success(ReorderResult(found.size, unavailable))
    }
}
