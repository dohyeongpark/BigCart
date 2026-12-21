package com.bigcart.customer

import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.home.HomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 홈 종 아이콘 빨간 점: 서버 알림함에 안 읽은 알림이 있을 때만 켠다(전에는 항상 켜져 있었다). */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeUnreadDotTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `알림이 없으면 점이 꺼진다`() = runTest(dispatcher) {
        val vm = vm(Result.success(emptyList()))
        advanceUntilIdle()
        assertFalse(vm.state.value.hasUnread)
    }

    @Test fun `모두 읽었으면 점이 꺼진다`() = runTest(dispatcher) {
        val vm = vm(Result.success(listOf(note(read = true))))
        advanceUntilIdle()
        assertFalse(vm.state.value.hasUnread)
    }

    @Test fun `안 읽은 알림이 있으면 점이 켜진다`() = runTest(dispatcher) {
        val vm = vm(Result.success(listOf(note(read = true), note(read = false))))
        advanceUntilIdle()
        assertTrue(vm.state.value.hasUnread)
    }

    @Test fun `알림함을 못 불러오면 점을 켜지 않는다`() = runTest(dispatcher) {
        val vm = vm(Result.failure(IllegalStateException("network")))
        advanceUntilIdle()
        assertFalse(vm.state.value.hasUnread)
    }

    private fun note(read: Boolean) = NotificationDto(1, "ORDER_STATUS", "주문 접수", "본문", 4, read, "2026-12-17T10:00:00")

    private fun vm(notifications: Result<List<NotificationDto>>) =
        HomeViewModel(NoProducts, StoreSelection(), CartRepository(EmptyCartDao()), NoOrders, Members(notifications))

    private class Members(private val result: Result<List<NotificationDto>>) : MemberRepository {
        override suspend fun getMe(): Result<MemberDto> = Result.failure(UnsupportedOperationException())
        override suspend fun updateNickname(nickname: String): Result<Unit> = Result.success(Unit)
        override suspend fun getNotifications() = result
        override suspend fun markAllNotificationsRead(): Result<Unit> = Result.success(Unit)
        override suspend fun deleteNotification(notificationId: Long): Result<Unit> = Result.success(Unit)
        override suspend fun registerFcmToken(token: String): Result<Unit> = Result.success(Unit)
    }

    private object NoProducts : ProductRepository {
        override suspend fun getStores(): Result<List<StoreDto>> = Result.success(emptyList())
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> =
            Result.success(PageResponse(emptyList(), page = 0, size = 0, totalElements = 0, last = true))
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = Result.failure(UnsupportedOperationException())
    }

    private object NoOrders : OrderRepository {
        override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> = Result.failure(UnsupportedOperationException())
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> = Result.failure(UnsupportedOperationException())
        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = Result.success(emptyList())
        override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> = Result.failure(UnsupportedOperationException())
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = Result.success(Unit)
    }

    private class EmptyCartDao : CartDao {
        private val items = MutableStateFlow(emptyList<CartItemEntity>())
        override fun observeAll(): Flow<List<CartItemEntity>> = items
        override suspend fun getAll() = items.value
        override suspend fun find(productId: Long): CartItemEntity? = null
        override suspend fun upsert(item: CartItemEntity) { items.value = items.value + item }
        override suspend fun delete(productId: Long) {}
        override suspend fun clear() { items.value = emptyList() }
    }
}
