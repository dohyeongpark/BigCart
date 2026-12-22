package com.bigcart.customer

import com.bigcart.ai.harness.Candidate
import com.bigcart.ai.ui.CartLine
import com.bigcart.ai.ui.CartUi
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.customer.data.repository.OrderRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.fake.FakeData
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.ai.AiCartViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** AI 장보기 [모두 담기]/[선택한 것만 담기]: 넘겨받은 후보를 장바구니에 넣고, 이미 있으면 수량을 더한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class AiCartViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val cart = offlineCart()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val orders = Quotes()
    private fun vm() = AiCartViewModel(cart, StoreSelection(), Stores(), orders)
    private fun candidate(id: Long, qty: Int) = Candidate(productId = id, name = "상품$id", category = "", unitPrice = 1_000, quantity = qty, reason = "테스트")

    @Test fun `담기를 누르면 후보 전부가 장바구니에 들어가고 몇 개 담았는지 알려 준다`() = runTest(dispatcher) {
        val vm = vm()
        val messages = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messages.collect { messages += it } }
        vm.addAll(listOf(candidate(7, 2), candidate(8, 1))); advanceUntilIdle()
        assertEquals(mapOf(7L to 2, 8L to 1), cart.quantities())
        assertEquals(listOf("2개를 장바구니에 담았어요"), messages)
        assertEquals("코스트코 대구점", vm.storeName.value)
    }

    @Test fun `이미 장바구니에 있는 상품은 수량을 더한다`() = runTest(dispatcher) {
        cart.add(7, "상품7", 1_000, 1) // 사용자가 직접 담은 1개
        vm().addAll(listOf(candidate(7, 2))); advanceUntilIdle()
        assertEquals(mapOf(7L to 3), cart.quantities())
    }

    @Test fun `후보의 사진 주소도 장바구니에 같이 담아 썸네일이 보이게 한다`() = runTest(dispatcher) {
        vm().addAll(listOf(candidate(7, 1).copy(imageUrl = "https://img.example/7.jpg"), candidate(8, 1))); advanceUntilIdle()
        assertEquals(mapOf(7L to "https://img.example/7.jpg", 8L to null), cart.items.first().associate { it.productId to it.imageUrl })
    }

    @Test fun `홈에서 담거나 장바구니에서 바꾸고 지운 것이 AI 화면 장바구니에 그대로 보인다`() = runTest(dispatcher) {
        cart.add(5, "계란", 9_000, 2)
        val vm = vm()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.cartUi.collect {} }
        advanceUntilIdle()
        assertEquals(CartUi(listOf(CartLine(5, "계란", 9_000, 2)), amount = 200), vm.cartUi.value)

        orders.calls = 0
        vm.addAll(listOf(candidate(7, 1), candidate(8, 1), candidate(9, 1))); advanceUntilIdle()
        assertEquals(1, orders.calls)
        cart.remove(8); cart.remove(9)
        cart.setQuantity(5, 3); advanceUntilIdle()
        assertEquals(mapOf(5L to 3, 7L to 1), vm.cartUi.value.lines.associate { it.productId to it.quantity })
        assertEquals(4, vm.cartUi.value.count)
        assertEquals(400, vm.cartUi.value.amount)

        cart.remove(5); cart.remove(7); advanceUntilIdle()
        assertEquals(CartUi(), vm.cartUi.value)
    }

    @Test fun `견적을 기다리거나 받지 못해도 담은 상품은 보이고 금액만 비운다`() = runTest(dispatcher) {
        cart.add(5, "계란", 9_000, 2)
        orders.delayMs = 10_000
        orders.offline = true
        val vm = vm()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.cartUi.collect {} }
        advanceTimeBy(1_000)
        assertEquals(CartUi(listOf(CartLine(5, "계란", 9_000, 2)), amount = null, updating = true), vm.cartUi.value)
        advanceTimeBy(10_000)
        assertEquals(CartUi(listOf(CartLine(5, "계란", 9_000, 2)), amount = null), vm.cartUi.value)
    }

    @Test fun `빈 목록이면 아무것도 담지 않는다`() = runTest(dispatcher) {
        vm().addAll(emptyList()); advanceUntilIdle()
        assertTrue(cart.quantities().isEmpty())
    }
}

/** 서버 견적 흉내: 앱이 계산한 값과 섞이지 않게 상품 금액을 수량 × 100 으로 준다. */
private class Quotes : OrderRepository {
    var delayMs = 0L
    var offline = false
    var calls = 0
    override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> {
        calls++
        delay(delayMs)
        if (offline) return Result.failure(ApiException(ApiErrorCode.NETWORK))
        val amount = request.items.sumOf { it.quantity } * 100
        return Result.success(QuoteResponse(amount, 0, 0, amount))
    }
    override suspend fun createOrder(request: CreateOrderRequest): Result<Long> = Result.failure(UnsupportedOperationException())
    override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = Result.failure(UnsupportedOperationException())
    override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> = Result.failure(UnsupportedOperationException())
    override suspend fun cancelOrder(orderId: Long): Result<Unit> = Result.failure(UnsupportedOperationException())
}

private class Stores : ProductRepository {
    override suspend fun getStores(): Result<List<StoreDto>> = Result.success(FakeData.stores)
    override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> =
        Result.failure(UnsupportedOperationException())
    override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = Result.failure(UnsupportedOperationException())
}
