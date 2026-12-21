package com.bigcart.customer

import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.ui.order.ADDRESS_NOT_FOUND
import com.bigcart.customer.ui.order.CheckoutViewModel
import com.bigcart.customer.ui.order.DELIVERY_TIME_PASSED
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** 주문서: 배송 주소를 좌표로 바꿔 견적·주문에 넣는다(서버는 좌표 없는 주문을 INVALID_INPUT 으로 거절한다). */
@OptIn(ExperimentalCoroutinesApi::class)
class CheckoutViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val daegu = LatLng(35.9, 128.6)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `주문에 주소와 좌표를 함께 보낸다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores())
        advanceUntilIdle()
        vm.setAddress("  대구 북구 검단로 97 "); vm.placeOrder(); advanceUntilIdle()
        val req = orders.created!!
        assertEquals("대구 북구 검단로 97", req.address)
        assertEquals(35.9, req.latitude!!, 0.0)
        assertEquals(128.6, req.longitude!!, 0.0)
        assertEquals(35.9, orders.lastQuote!!.latitude!!, 0.0)
        assertEquals(77L, vm.state.value.createdOrderId)
    }

    @Test fun `주소를 좌표로 못 바꾸면 주문하지 않는다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { null }, Stores())
        advanceUntilIdle()
        vm.setAddress("어딘지 모를 곳"); vm.placeOrder(); advanceUntilIdle()
        assertNull(orders.created)
        assertEquals(ADDRESS_NOT_FOUND, vm.state.value.error)
    }

    @Test fun `서버가 배송 불가라고 하면 주문하지 않고 사유를 보여 준다`() = runTest(dispatcher) {
        val orders = RecordingOrders(availableWithCoords = false)
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores())
        advanceUntilIdle()
        vm.setAddress("서울 중구 세종대로 110"); vm.placeOrder(); advanceUntilIdle()
        assertNull(orders.created)
        assertEquals(false, vm.state.value.quote?.deliveryAvailable)
        assertEquals(false, vm.state.value.loading)
    }

    @Test fun `주소가 비면 좌표를 찾지 않는다`() = runTest(dispatcher) {
        var asked = 0
        val vm = CheckoutViewModel(cart(), RecordingOrders(), StoreSelection(), { asked++; daegu }, Stores())
        advanceUntilIdle()
        vm.placeOrder(); advanceUntilIdle()
        assertEquals(0, asked)
        assertEquals("배송 주소를 입력해 주세요.", vm.state.value.error)
    }

    private fun clockAt(time: String) = Clock.fixed(Instant.parse("2026-12-21T${time}:00+09:00"), ZoneId.of("Asia/Seoul"))

    @Test fun `배달 시간을 고르면 시트가 닫히고 주문할 수 있다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores()).apply { clock = clockAt("13:00") }
        advanceUntilIdle()
        vm.openTimeSheet()
        val slot = vm.state.value.timeSheet!!.first().slots.first()
        vm.setDeliverySlot(slot)
        assertNull(vm.state.value.timeSheet)
        assertEquals(slot, vm.state.value.deliverySlot)
        vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()
        assertEquals(77L, vm.state.value.createdOrderId)
    }

    @Test fun `고른 배달 시간이 지나면 주문하지 않는다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores()).apply { clock = clockAt("13:00") }
        advanceUntilIdle()
        vm.openTimeSheet()
        vm.setDeliverySlot(vm.state.value.timeSheet!!.first().slots.first())
        vm.clock = clockAt("13:30")
        vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()
        assertNull(orders.created)
        assertEquals(DELIVERY_TIME_PASSED, vm.state.value.error)
    }

    @Test fun `주소를 정하면 바로 서버 판정과 매장 거리를 받는다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { LatLng(35.93, 128.62) }, Stores())
        advanceUntilIdle()
        vm.confirmAddress(" 대구 북구 산격동 ", "문 앞에 놓아 주세요")
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals("대구 북구 산격동", s.address)
        assertEquals(35.93, orders.lastQuote!!.latitude!!, 0.0)
        assertEquals(true, s.quote?.deliveryAvailable)
        assertEquals(2_630.0, s.storeDistanceM!!, 50.0)
        assertNull(orders.created)
    }

    @Test fun `요청 사항을 주문에 함께 보낸다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores())
        advanceUntilIdle()
        vm.confirmAddress("대구 북구 검단로 97", " 문 앞에 놓아 주세요 "); advanceUntilIdle()
        vm.placeOrder(); advanceUntilIdle()
        assertEquals("문 앞에 놓아 주세요", orders.created!!.requestNote)
    }

    private class Stores : ProductRepository {
        override suspend fun getStores(): Result<List<StoreDto>> =
            Result.success(listOf(StoreDto(1, "코스트코 대구점", "대구 북구 검단로 97", 35.90637, 128.618092)))
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> =
            Result.failure(UnsupportedOperationException())
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = Result.failure(UnsupportedOperationException())
    }

    private fun cart() = CartRepository(MemCartDao(listOf(CartItemEntity(5, 1, "유기농 계란", 19_990, 1))))

    private class MemCartDao(initial: List<CartItemEntity>) : CartDao {
        private val items = MutableStateFlow(initial)
        override fun observeAll(): Flow<List<CartItemEntity>> = items
        override suspend fun getAll() = items.value
        override suspend fun find(productId: Long) = items.value.firstOrNull { it.productId == productId }
        override suspend fun upsert(item: CartItemEntity) { items.value = items.value.filter { it.productId != item.productId } + item }
        override suspend fun delete(productId: Long) { items.value = items.value.filter { it.productId != productId } }
        override suspend fun clear() { items.value = emptyList() }
    }

    /** 좌표가 있는 견적에만 [availableWithCoords] 를 적용한다(서버 20km 판정 흉내). */
    private class RecordingOrders(private val availableWithCoords: Boolean = true) : OrderRepository {
        var lastQuote: QuoteRequest? = null
        var created: CreateOrderRequest? = null
        override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> {
            lastQuote = request
            val available = request.latitude == null || availableWithCoords
            return Result.success(QuoteResponse(19_990, 1_999, 3_500, 25_489, available, if (available) null else "20km 밖이에요"))
        }
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> { created = request; return Result.success(77L) }
        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = Result.success(emptyList())
        override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> = Result.failure(UnsupportedOperationException())
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = Result.success(Unit)
    }
}
