package com.bigcart.customer

import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.ProductSearchRule
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.home.HomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** 홈 검색어: 서버 한도(50자)보다 길게 보내지 않는다. 넘겨 보내면 GET /api/products 가 INVALID_INPUT 으로 거절한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeSearchKeywordTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `한도보다 길게 적으면 한도까지만 남기고 그 값으로 검색한다`() = runTest(dispatcher) {
        val products = RecordingProducts()
        val vm = HomeViewModel(products, StoreSelection(), offlineCart(), NoOrders, NoMembers)
        advanceUntilIdle()

        vm.onQuery("가".repeat(ProductSearchRule.MAX_KEYWORD + 10))
        vm.load()
        advanceUntilIdle()

        assertEquals("가".repeat(ProductSearchRule.MAX_KEYWORD), vm.state.value.query)
        assertEquals("가".repeat(ProductSearchRule.MAX_KEYWORD), products.keywords.last())
    }

    @Test fun `짧은 검색어는 그대로 보내고 비우면 검색어 없이 부른다`() = runTest(dispatcher) {
        val products = RecordingProducts()
        val vm = HomeViewModel(products, StoreSelection(), offlineCart(), NoOrders, NoMembers)
        advanceUntilIdle()

        vm.onQuery("100% 우유_1L")
        vm.load()
        advanceUntilIdle()
        assertEquals("100% 우유_1L", products.keywords.last())

        vm.onQuery("")
        vm.load()
        advanceUntilIdle()
        assertNull(products.keywords.last())
    }

    private class RecordingProducts : ProductRepository {
        val keywords = mutableListOf<String?>()
        override suspend fun getStores(): Result<List<StoreDto>> = Result.success(emptyList())
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> {
            keywords += keyword
            return Result.success(PageResponse(emptyList(), page = 0, size = 0, totalElements = 0, last = true))
        }
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = Result.failure(UnsupportedOperationException())
    }

    private object NoMembers : MemberRepository {
        override suspend fun getMe(): Result<MemberDto> = Result.failure(UnsupportedOperationException())
        override suspend fun updateNickname(nickname: String): Result<Unit> = Result.success(Unit)
        override suspend fun getNotifications(): Result<List<NotificationDto>> = Result.success(emptyList())
        override suspend fun markAllNotificationsRead(): Result<Unit> = Result.success(Unit)
        override suspend fun deleteNotification(notificationId: Long): Result<Unit> = Result.success(Unit)
        override suspend fun registerFcmToken(token: String): Result<Unit> = Result.success(Unit)
    }

    private object NoOrders : OrderRepository {
        override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> = Result.failure(UnsupportedOperationException())
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> = Result.failure(UnsupportedOperationException())
        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = Result.success(emptyList())
        override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> = Result.failure(UnsupportedOperationException())
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = Result.success(Unit)
    }
}
