package com.bigcart.customer

import androidx.lifecycle.SavedStateHandle
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.customer.data.Reorder
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.order.OrderDetailViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** SCRUM-95: 주문 상세를 열어 둔 채로 상태가 바뀌면 화면을 나갔다 오지 않아도 바뀐다. */
@OptIn(ExperimentalCoroutinesApi::class)
class OrderDetailPollingTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val orders = ChangingOrder()
    private fun vm() = OrderDetailViewModel(
        SavedStateHandle(mapOf("orderId" to 5L)), orders,
        Reorder(orders, NoProducts, CartRepository(NoCart), StoreSelection()),
    )

    private fun OrderDetailViewModel.shown() = (state.value as UiState.Success).data

    @Test fun `열어 둔 동안 쇼퍼가 담으면 다음 주기에 담음으로 바뀐다`() = runTest(dispatcher) {
        val vm = vm()
        vm.load(); advanceUntilIdle()
        assertEquals(ItemStatus.PENDING, vm.shown().items[0].status)

        val polling = launch { vm.pollWhileVisible(intervalMs = 10_000) }
        orders.status = OrderStatus.SHOPPING
        orders.item = ItemStatus.PICKED
        advanceTimeBy(9_999); runCurrent()
        assertEquals(ItemStatus.PENDING, vm.shown().items[0].status)
        advanceTimeBy(1); runCurrent()
        assertEquals(ItemStatus.PICKED, vm.shown().items[0].status)
        assertEquals(OrderStatus.SHOPPING, vm.shown().status)
        polling.cancel()
    }

    @Test fun `수령 완료가 되면 더 부르지 않는다`() = runTest(dispatcher) {
        val vm = vm()
        vm.load(); advanceUntilIdle()
        val polling = launch { vm.pollWhileVisible(intervalMs = 10_000) }
        orders.status = OrderStatus.COMPLETED
        advanceTimeBy(10_001); runCurrent()
        val calls = orders.calls
        advanceTimeBy(60_000); runCurrent()
        assertEquals(calls, orders.calls)
        assertTrue(polling.isCompleted)
    }

    @Test fun `취소된 주문은 처음부터 부르지 않는다`() = runTest(dispatcher) {
        orders.status = OrderStatus.CANCELED
        val vm = vm()
        vm.load(); advanceUntilIdle()
        val polling = launch { vm.pollWhileVisible(intervalMs = 10_000) }
        advanceTimeBy(30_000); runCurrent()
        assertEquals(1, orders.calls)
        assertTrue(polling.isCompleted)
    }

    @Test fun `재조회가 실패해도 보던 화면은 그대로 둔다`() = runTest(dispatcher) {
        val vm = vm()
        vm.load(); advanceUntilIdle()
        val polling = launch { vm.pollWhileVisible(intervalMs = 10_000) }
        orders.fail = true
        advanceTimeBy(10_001); runCurrent()
        assertEquals(OrderStatus.ASSIGNED, vm.shown().status)
        polling.cancel()
    }

    // ---------- 가짜 ----------

    private class ChangingOrder : OrderRepository {
        var status = OrderStatus.ASSIGNED
        var item = ItemStatus.PENDING
        var fail = false
        var calls = 0
        override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> {
            calls++
            if (fail) return Result.failure(IllegalStateException("네트워크"))
            return Result.success(
                OrderDetailDto(
                    orderId, "코스트코 대구점", status,
                    items = listOf(OrderItemDto(1, "그릭요거트", 1, 21_990, item)),
                    itemsAmount = 21_990, serviceFee = 0, deliveryFee = 0, totalAmount = 21_990, createdAt = "2026-12-21T10:00:00",
                ),
            )
        }
        override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> = error("안 씀")
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> = error("안 씀")
        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = error("안 씀")
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = error("안 씀")
    }

    private object NoProducts : ProductRepository {
        override suspend fun getProduct(productId: Long) = error("안 씀")
        override suspend fun getStores() = error("안 씀")
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int) = error("안 씀")
    }

    private object NoCart : CartDao {
        override fun observeAll() = MutableStateFlow(emptyList<CartItemEntity>())
        override suspend fun getAll() = emptyList<CartItemEntity>()
        override suspend fun find(productId: Long): CartItemEntity? = null
        override suspend fun upsert(item: CartItemEntity) = Unit
        override suspend fun delete(productId: Long) = Unit
        override suspend fun clear() = Unit
    }
}
