package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.customer.data.CartSummary
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.quoted
import com.bigcart.customer.data.repository.OrderRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** 장바구니 금액 줄: 견적을 받지 못하면 "계산 중"으로 남지 않고 이유를 보여 준다. */
class CartQuoteTest {
    private val items = listOf(CartItemEntity(1, 1, "우유", 7_980, 2), CartItemEntity(2, 1, "계란", 9_490, 1))

    private class Orders(private val answer: Result<QuoteResponse>) : OrderRepository {
        override suspend fun quote(request: QuoteRequest) = answer
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> = Result.failure(UnsupportedOperationException())
        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = Result.success(emptyList())
        override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> = Result.failure(UnsupportedOperationException())
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = Result.success(Unit)
    }

    private suspend fun summary(answer: Result<QuoteResponse>, of: List<CartItemEntity> = items): CartSummary =
        flowOf(of).quoted(Orders(answer)) { 1L }.first()

    private fun refused(code: ApiErrorCode, serverMessage: String? = null) =
        Result.failure<QuoteResponse>(ApiException(code, serverMessage = serverMessage, httpStatus = 400))

    @Test fun `견적을 받으면 서버가 준 상품 금액을 보여 준다`() = runTest {
        assertEquals(CartSummary(3, 25_450), summary(Result.success(QuoteResponse(25_450, 2_545, 3_500, 31_495, true, null))))
    }

    @Test fun `한도를 넘으면 서버가 준 문구를 보여 주고 주문을 막는다`() = runTest {
        val amount = "한 번에 주문할 수 있는 상품 금액은 1,000만 원까지예요."
        assertEquals(
            CartSummary(3, null, error = amount, orderBlocked = true),
            summary(refused(ApiErrorCode.ORDER_AMOUNT_LIMIT_EXCEEDED, amount)),
        )
        val kinds = "한 번에 주문할 수 있는 상품은 100가지까지예요."
        assertEquals(
            CartSummary(3, null, error = kinds, orderBlocked = true),
            summary(refused(ApiErrorCode.ORDER_ITEM_LIMIT_EXCEEDED, kinds)),
        )
    }

    @Test fun `서버 문구가 없어도 한도를 넘었다고 알리고 주문을 막는다`() = runTest {
        assertEquals(
            CartSummary(3, null, error = ApiErrorCode.ORDER_ITEM_LIMIT_EXCEEDED.message, orderBlocked = true),
            summary(refused(ApiErrorCode.ORDER_ITEM_LIMIT_EXCEEDED)),
        )
    }

    @Test fun `연결이 끊기면 이유만 보여 주고 주문서로 가는 것은 막지 않는다`() = runTest {
        assertEquals(
            CartSummary(3, null, error = ApiErrorCode.NETWORK.message),
            summary(Result.failure(ApiException(ApiErrorCode.NETWORK))),
        )
    }

    @Test fun `다른 오류는 서버 문구가 아니라 앱 문구를 보여 준다`() = runTest {
        assertEquals(
            CartSummary(3, null, error = ApiErrorCode.INVALID_INPUT.message),
            summary(refused(ApiErrorCode.INVALID_INPUT, "items[0].quantity: 1 이상이어야 합니다")),
        )
        assertEquals(CartSummary(3, null, error = "금액을 불러오지 못했어요."), summary(Result.failure(IllegalStateException("boom"))))
    }

    @Test fun `고른 상품이 없으면 견적을 받지 않는다`() = runTest {
        assertEquals(CartSummary(0, null), summary(refused(ApiErrorCode.NETWORK), of = emptyList()))
    }
}
