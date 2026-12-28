package com.bigcart.customer

import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.Reorder
import com.bigcart.customer.data.repository.ORDER_PAGE_SIZE
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.order.OrderListMore
import com.bigcart.customer.ui.order.OrderListViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** 주문내역: 서버가 [ORDER_PAGE_SIZE] 건씩 나눠 주는 주문을 목록 끝에서 이어 붙인다. */
@OptIn(ExperimentalCoroutinesApi::class)
class OrderListPagingTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `한 묶음보다 적게 오면 더 불러오지 않는다`() = runTest(dispatcher) {
        val server = PagedOrders(total = 3)
        val vm = vm(server)
        vm.load(); advanceUntilIdle()
        assertEquals(OrderListMore.End, vm.more.value)
        vm.loadMore(); advanceUntilIdle()
        assertEquals(listOf<Long?>(null), server.requests)
        assertEquals(3, vm.ids().size)
    }

    @Test fun `끝까지 내려가면 다음 묶음을 이어 붙이고 다 받으면 멈춘다`() = runTest(dispatcher) {
        val server = PagedOrders(total = ORDER_PAGE_SIZE * 2 + 5)
        val vm = vm(server)
        vm.load(); advanceUntilIdle()
        assertEquals(OrderListMore.HasMore, vm.more.value)
        assertEquals(ORDER_PAGE_SIZE, vm.ids().size)

        vm.loadMore(); advanceUntilIdle()
        assertEquals(OrderListMore.HasMore, vm.more.value)
        vm.loadMore(); advanceUntilIdle()
        assertEquals(OrderListMore.End, vm.more.value)
        assertEquals(server.all.map { it.id }, vm.ids())
        // 앞 묶음의 마지막 주문 번호를 기준으로 보낸다
        assertEquals(listOf(null, server.all[ORDER_PAGE_SIZE - 1].id, server.all[ORDER_PAGE_SIZE * 2 - 1].id), server.requests)
    }

    @Test fun `불러오는 중에 또 불러 달라고 해도 한 번만 요청한다`() = runTest(dispatcher) {
        val server = PagedOrders(total = ORDER_PAGE_SIZE + 5)
        val vm = vm(server)
        vm.load(); advanceUntilIdle()
        vm.loadMore(); vm.loadMore()
        assertEquals(OrderListMore.Loading, vm.more.value)
        advanceUntilIdle()
        assertEquals(2, server.requests.size)
        assertEquals(server.all.map { it.id }, vm.ids())
    }

    @Test fun `다시 읽어도 더 불러온 오래된 주문은 남고 새 주문이 앞에 붙는다`() = runTest(dispatcher) {
        val server = PagedOrders(total = ORDER_PAGE_SIZE + 5)
        val vm = vm(server)
        vm.load(); advanceUntilIdle()
        vm.loadMore(); advanceUntilIdle()
        assertEquals(OrderListMore.End, vm.more.value)

        server.addNewest()
        vm.load(); advanceUntilIdle()
        assertEquals(server.all.map { it.id }, vm.ids())
        assertEquals(OrderListMore.End, vm.more.value)
    }

    @Test fun `다음 묶음을 못 받으면 목록은 그대로 두고 다시 시도할 수 있다`() = runTest(dispatcher) {
        val server = PagedOrders(total = ORDER_PAGE_SIZE + 5)
        val vm = vm(server)
        vm.load(); advanceUntilIdle()
        server.failMore = true
        vm.loadMore(); advanceUntilIdle()
        assertEquals(OrderListMore.Failed, vm.more.value)
        assertEquals(ORDER_PAGE_SIZE, vm.ids().size)

        server.failMore = false
        vm.loadMore(); advanceUntilIdle()
        assertEquals(OrderListMore.End, vm.more.value)
        assertEquals(server.all.map { it.id }, vm.ids())
    }

    @Test fun `나눠 주지 않는 이전 서버가 전체를 다시 줘도 주문이 겹치지 않는다`() = runTest(dispatcher) {
        val server = PagedOrders(total = ORDER_PAGE_SIZE + 5, paged = false)
        val vm = vm(server)
        vm.load(); advanceUntilIdle()
        assertEquals(ORDER_PAGE_SIZE + 5, vm.ids().size)
        vm.loadMore(); advanceUntilIdle()
        assertEquals(OrderListMore.End, vm.more.value)
        assertEquals(server.all.map { it.id }, vm.ids())
    }

    private fun vm(server: PagedOrders) = OrderListViewModel(server, Reorder(server, NoProducts, offlineCart(emptyList())))

    private fun OrderListViewModel.ids() = (state.value as UiState.Success).data.map { it.id }

    /** 서버 흉내: 최근 주문부터 [ORDER_PAGE_SIZE] 건, beforeId 가 있으면 그 주문 뒤부터. */
    private class PagedOrders(total: Int, private val paged: Boolean = true) : OrderRepository {
        var all = (total downTo 1).map { order(it.toLong()) }
        /** 요청마다 받은 beforeId(첫 묶음은 null). */
        val requests = mutableListOf<Long?>()
        var failMore = false

        fun addNewest() { all = listOf(order(all.first().id + 1)) + all }

        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> {
            requests += null
            return Result.success(if (paged) all.take(ORDER_PAGE_SIZE) else all)
        }
        override suspend fun getMyOrdersBefore(beforeId: Long): Result<List<OrderSummaryDto>> {
            requests += beforeId
            if (failMore) return Result.failure(ApiException(ApiErrorCode.NETWORK))
            return Result.success(if (paged) all.dropWhile { it.id != beforeId }.drop(1).take(ORDER_PAGE_SIZE) else all)
        }
        override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> = error("안 씀")
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> = error("안 씀")
        override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> = error("안 씀")
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = error("안 씀")

        private companion object {
            fun order(id: Long) = OrderSummaryDto(id, "코스트코 대구점", OrderStatus.COMPLETED, 10_000, "2026-12-12T10:02:00", 1)
        }
    }

    private object NoProducts : ProductRepository {
        override suspend fun getStores(): Result<List<StoreDto>> = error("안 씀")
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> = error("안 씀")
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = error("안 씀")
    }
}
