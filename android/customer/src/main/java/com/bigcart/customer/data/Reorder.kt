package com.bigcart.customer.data

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.customer.data.cart.CART_FULL_MESSAGE
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import javax.inject.Inject

/** 재주문 결과. [unavailable] 은 지금은 팔지 않아 담지 못한 상품 수, [full] 은 장바구니가 가득 차 담지 못한 상품 수. */
data class ReorderResult(val added: Int, val unavailable: Int, val full: Int = 0) {
    val message: String
        get() = when {
            full > 0 && added == 0 -> CART_FULL_MESSAGE
            full > 0 -> "상품 ${added}개를 담았어요. $CART_FULL_MESSAGE"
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
        val added = found.count { (p, quantity) -> cart.add(p.id, p.name, p.price, quantity) }
        return Result.success(ReorderResult(added, unavailable, full = found.size - added))
    }
}

/** 다시 담기 확인 화면의 한 줄. [currentPrice] 가 null 이면 지금 살 수 없는 상품(품절). */
data class ReorderLine(
    val productId: Long,
    val name: String,
    val quantity: Int,
    /** 지난 주문 때 단가(서버 주문 값). */
    val lastPrice: Int,
    /** 지금 단가(서버 상품 값). */
    val currentPrice: Int?,
    val imageUrl: String? = null,
) {
    val available: Boolean get() = currentPrice != null
}

/**
 * 시안 12-21 customerReorderReviewScreen "장바구니에 다시 담기".
 * [itemsAmount] 는 담을 수 있는 상품을 서버 견적(POST /api/orders/quote)에 물어본 값이다. 못 받으면 null("—").
 */
data class ReorderPreview(
    val orderId: Long,
    val storeName: String,
    val lines: List<ReorderLine>,
    val itemsAmount: Int?,
) {
    val availableLines: List<ReorderLine> get() = lines.filter { it.available }
    val soldOutCount: Int get() = lines.count { !it.available }
}

/** 다시 담기 전에 지금 가격·판매 여부를 확인하고, 확인한 상품만 담는다. */
class ReorderReview @Inject constructor(
    private val orders: OrderRepository,
    private val products: ProductRepository,
    private val cart: CartRepository,
    private val storeSelection: StoreSelection,
) {
    suspend fun preview(orderId: Long): Result<ReorderPreview> {
        val order = orders.getOrder(orderId).getOrElse { return Result.failure(it) }
        val lines = order.items.map { item ->
            val product = products.getProduct(item.productId).getOrElse { e ->
                if ((e as? ApiException)?.code != ApiErrorCode.NOT_FOUND) return Result.failure(e)
                null
            }
            ReorderLine(item.productId, product?.name ?: item.name, item.quantity, item.price, product?.price, item.imageUrl)
        }
        val available = lines.filter { it.available }
        val amount = if (available.isEmpty()) 0 else orders.quote(
            QuoteRequest(storeSelection.storeId.value, available.map { OrderItemRequest(it.productId, it.quantity) }),
        ).getOrNull()?.itemsAmount
        return Result.success(ReorderPreview(orderId, order.storeName, lines, amount))
    }

    /** 확인한 상품을 담는다. 이미 담긴 상품은 수량만 늘어난다. */
    suspend fun add(preview: ReorderPreview): ReorderResult {
        val lines = preview.availableLines
        val added = lines.count { l -> cart.add(l.productId, l.name, l.currentPrice ?: return@count false, l.quantity, imageUrl = l.imageUrl) }
        return ReorderResult(added, preview.soldOutCount, full = lines.size - added)
    }
}
