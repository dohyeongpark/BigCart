package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.ui.order.ADDRESS_NOT_FOUND
import com.bigcart.customer.ui.order.CheckoutStep
import com.bigcart.customer.ui.order.CheckoutViewModel
import com.bigcart.customer.ui.order.deliveryDates
import com.bigcart.customer.ui.order.deliveryTimes
import com.bigcart.customer.ui.order.DELIVERY_TIME_PASSED
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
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
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses())
        advanceUntilIdle()
        vm.setAddress("  대구 북구 검단로 97 "); vm.placeOrder(); advanceUntilIdle()
        val req = orders.created!!
        assertEquals("대구 북구 검단로 97", req.address)
        assertEquals(35.9, req.latitude!!, 0.0)
        assertEquals(128.6, req.longitude!!, 0.0)
        assertEquals(35.9, orders.lastQuote!!.latitude!!, 0.0)
        assertEquals(77L, vm.state.value.createdOrderId)
    }

    @Test fun `주문에 화면에 보인 결제 금액과 주문 키를 함께 보낸다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses())
        advanceUntilIdle()
        assertEquals(25_489, vm.state.value.quote!!.totalAmount)
        vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()
        assertEquals(25_489, orders.created!!.expectedAmount)
        assertEquals(36, orders.created!!.clientOrderKey!!.length)
    }

    @Test fun `응답을 못 받아 다시 눌러도 같은 주문 키를 보낸다`() = runTest(dispatcher) {
        val orders = RecordingOrders(failure = ApiException(ApiErrorCode.NETWORK))
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses())
        advanceUntilIdle()
        vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()
        val firstKey = orders.created!!.clientOrderKey
        assertNull(vm.state.value.createdOrderId)

        orders.failure = null
        vm.placeOrder(); advanceUntilIdle()
        assertEquals(77L, vm.state.value.createdOrderId)
        assertEquals(firstKey, orders.created!!.clientOrderKey)
    }

    @Test fun `주문서를 새로 열면 주문 키가 달라진다`() = runTest(dispatcher) {
        val keys = List(2) {
            val orders = RecordingOrders()
            val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses())
            advanceUntilIdle()
            vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()
            orders.created!!.clientOrderKey
        }
        assertTrue(keys[0] != keys[1])
    }

    @Test fun `금액이 바뀌었다고 하면 견적을 다시 받아 바뀐 금액과 문구를 보여 준다`() = runTest(dispatcher) {
        val orders = RecordingOrders(failure = ApiException(ApiErrorCode.ORDER_AMOUNT_CHANGED))
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses())
        advanceUntilIdle()
        // 주문을 거절한 뒤의 견적부터 금액이 오른다(주문 직전 견적과 주문 사이에 가격이 바뀐 경우).
        orders.onFailedCreate = { orders.total = 26_489 }
        vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()
        assertEquals(25_489, orders.created!!.expectedAmount)
        assertNull(vm.state.value.createdOrderId)
        assertEquals(ApiErrorCode.ORDER_AMOUNT_CHANGED.message, vm.state.value.error)
        assertEquals(26_489, vm.state.value.quote!!.totalAmount)
        assertEquals(false, vm.state.value.loading)

        // 바뀐 금액을 보고 다시 누르면 그 금액으로 주문한다.
        orders.failure = null
        vm.placeOrder(); advanceUntilIdle()
        assertEquals(26_489, orders.created!!.expectedAmount)
        assertEquals(77L, vm.state.value.createdOrderId)
    }

    @Test fun `주문 직전 견적이 화면 금액과 달라도 화면에 보이던 금액을 보낸다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses())
        advanceUntilIdle()
        orders.total = 26_489
        vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()
        assertEquals(25_489, orders.created!!.expectedAmount)
    }

    @Test fun `주소를 좌표로 못 바꾸면 주문하지 않는다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { null }, Stores(), Addresses())
        advanceUntilIdle()
        vm.setAddress("어딘지 모를 곳"); vm.placeOrder(); advanceUntilIdle()
        assertNull(orders.created)
        assertEquals(ADDRESS_NOT_FOUND, vm.state.value.error)
    }

    @Test fun `서버가 배송 불가라고 하면 주문하지 않고 사유를 보여 준다`() = runTest(dispatcher) {
        val orders = RecordingOrders(availableWithCoords = false)
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses())
        advanceUntilIdle()
        vm.setAddress("서울 중구 세종대로 110"); vm.placeOrder(); advanceUntilIdle()
        assertNull(orders.created)
        assertEquals(false, vm.state.value.quote?.deliveryAvailable)
        assertEquals(false, vm.state.value.loading)
    }

    @Test fun `주소가 비면 좌표를 찾지 않는다`() = runTest(dispatcher) {
        var asked = 0
        val vm = CheckoutViewModel(cart(), RecordingOrders(), StoreSelection(), { asked++; daegu }, Stores(), Addresses())
        advanceUntilIdle()
        vm.placeOrder(); advanceUntilIdle()
        assertEquals(0, asked)
        assertEquals("배송 주소를 입력해 주세요.", vm.state.value.error)
    }

    private fun clockAt(time: String) = Clock.fixed(Instant.parse("2026-12-21T${time}:00+09:00"), ZoneId.of("Asia/Seoul"))

    @Test fun `배달 시간을 고르면 시트가 닫히고 주문할 수 있다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses()).apply { clock = clockAt("13:00") }
        advanceUntilIdle()
        vm.openTimeSheet()
        assertEquals(CheckoutStep.Calendar, vm.state.value.step)
        val date = deliveryDates(vm.now()).first()
        vm.selectDate(date)
        assertEquals(CheckoutStep.Form, vm.state.value.step)
        val time = deliveryTimes(date, vm.now()).first()
        vm.selectTime(time)
        assertEquals(time, vm.state.value.deliveryTime)
        vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()
        assertEquals(77L, vm.state.value.createdOrderId)
        assertEquals("2026-12-21", orders.created!!.deliveryDate)
        assertEquals("16:00", orders.created!!.deliveryTime)
    }

    @Test fun `날짜를 바꿔도 고를 수 있는 시간은 남고 너무 이른 시간은 풀린다`() = runTest(dispatcher) {
        val vm = CheckoutViewModel(cart(), RecordingOrders(), StoreSelection(), { daegu }, Stores(), Addresses()).apply { clock = clockAt("13:00") }
        advanceUntilIdle()
        vm.selectDate(LocalDate.of(2026, 12, 24)); vm.selectTime(LocalTime.of(18, 0))
        vm.selectDate(LocalDate.of(2026, 12, 21))
        assertEquals(LocalTime.of(18, 0), vm.state.value.deliveryTime)
        vm.selectDate(LocalDate.of(2026, 12, 24)); vm.selectTime(LocalTime.of(11, 0))
        vm.selectDate(LocalDate.of(2026, 12, 21))
        assertNull(vm.state.value.deliveryTime)
    }

    @Test fun `서버가 쓸 수 없는 시간이라고 하면 시간을 다시 고르게 한다`() = runTest(dispatcher) {
        val orders = RecordingOrders(failure = ApiException(ApiErrorCode.DELIVERY_SLOT_CLOSED))
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses()).apply { clock = clockAt("13:00") }
        advanceUntilIdle()
        val date = LocalDate.of(2026, 12, 24)
        vm.selectDate(date); vm.selectTime(LocalTime.of(20, 0))
        vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()
        assertNull(vm.state.value.createdOrderId)
        assertEquals(ApiErrorCode.DELIVERY_SLOT_CLOSED.message, vm.state.value.error)
        assertEquals(date, vm.state.value.deliveryDate)
        assertNull(vm.state.value.deliveryTime)
    }

    @Test fun `고른 배달 시간이 지나면 주문하지 않는다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses()).apply { clock = clockAt("13:00") }
        advanceUntilIdle()
        vm.openTimeSheet()
        val date = deliveryDates(vm.now()).first()
        vm.selectDate(date)
        vm.selectTime(deliveryTimes(date, vm.now()).first())
        vm.clock = clockAt("13:01")
        vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()
        assertNull(orders.created)
        assertEquals(DELIVERY_TIME_PASSED, vm.state.value.error)
    }

    @Test fun `주소를 정하면 바로 서버 판정과 매장 거리를 받는다`() = runTest(dispatcher) {
        val orders = RecordingOrders()
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { LatLng(35.93, 128.62) }, Stores(), Addresses())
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
        val vm = CheckoutViewModel(cart(), orders, StoreSelection(), { daegu }, Stores(), Addresses())
        advanceUntilIdle()
        vm.confirmAddress("대구 북구 검단로 97", " 문 앞에 놓아 주세요 "); advanceUntilIdle()
        vm.placeOrder(); advanceUntilIdle()
        assertEquals("문 앞에 놓아 주세요", orders.created!!.requestNote)
    }

    @Test fun `주문서를 연 뒤 다른 기기에서 담은 상품은 주문하지도 지우지도 않는다`() = runTest(dispatcher) {
        val server = CartServer().apply { carts[1] = mapOf(5L to 1) }
        val phone = CartDevice(server, CoroutineScope(dispatcher), loggedIn = 1)
        fun addOnOtherPhone(productId: Long) {
            server.carts[1] = server.carts.getValue(1) + (productId to 2)
        }
        // 주문을 보내는 사이 다른 기기가 7 을 담는다. 서버는 주문을 저장하면서 주문한 상품(5)만 장바구니에서 뺀다.
        val orders = RecordingOrders(onCreate = { addOnOtherPhone(7); server.order(1, listOf(5L)) })
        advanceUntilIdle()
        val vm = CheckoutViewModel(phone.cart, orders, StoreSelection(), { daegu }, Stores(), Addresses())
        advanceUntilIdle()
        addOnOtherPhone(6)
        phone.cart.requestSync(); advanceUntilIdle()
        assertTrue(6L in phone.cart.quantities())
        vm.setAddress("대구 북구 검단로 97"); vm.placeOrder(); advanceUntilIdle()

        assertEquals(77L, vm.state.value.createdOrderId)
        assertEquals(listOf(OrderItemRequest(5, 1)), orders.lastQuote!!.items)
        assertEquals(listOf(OrderItemRequest(5, 1)), orders.created!!.items)
        assertEquals(mapOf(6L to 2, 7L to 2), phone.cart.quantities())
        assertEquals(mapOf(6L to 2, 7L to 2), server.carts[1])
    }

    private class Stores : ProductRepository {
        override suspend fun getStores(): Result<List<StoreDto>> =
            Result.success(listOf(StoreDto(1, "코스트코 대구점", "대구 북구 검단로 97", 35.90637, 128.618092)))
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> =
            Result.failure(UnsupportedOperationException())
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = Result.failure(UnsupportedOperationException())
    }

    private fun cart() = offlineCart(listOf(CartItemEntity(5, 1, "유기농 계란", 19_990, 1)))

    /** 좌표가 있는 견적에만 [availableWithCoords] 를 적용한다(서버 20km 판정 흉내). */
    private class RecordingOrders(
        private val availableWithCoords: Boolean = true,
        var failure: ApiException? = null,
        private val onCreate: suspend () -> Unit = {},
    ) : OrderRepository {
        var lastQuote: QuoteRequest? = null
        var created: CreateOrderRequest? = null
        /** 견적이 돌려줄 결제 예정 금액. */
        var total = 25_489
        var onFailedCreate: () -> Unit = {}
        override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> {
            lastQuote = request
            val available = request.latitude == null || availableWithCoords
            return Result.success(QuoteResponse(19_990, 1_999, 3_500, total, available, if (available) null else "20km 밖이에요"))
        }
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> {
            created = request
            failure?.let { onFailedCreate(); return Result.failure(it) }
            onCreate()
            return Result.success(77L)
        }
        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = Result.success(emptyList())
        override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> = Result.failure(UnsupportedOperationException())
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = Result.success(Unit)
    }
}
