package com.bigcart.customer

import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.fake.FakeProductRepository
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.ui.order.ADDRESS_DETAIL_MAX
import com.bigcart.customer.ui.order.ADDRESS_ROAD_MAX
import com.bigcart.customer.ui.order.AddressPicker
import com.bigcart.customer.ui.order.CheckoutStep
import com.bigcart.customer.ui.order.CheckoutViewModel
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

/** 새 배송지의 도로명·상세 주소는 서버가 받는 길이(150자·100자)까지만 보낸다. 넘으면 서버가 400 으로 거절한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class AddressLengthLimitTest {
    private val dispatcher = StandardTestDispatcher()
    private val longRoad = "가".repeat(ADDRESS_ROAD_MAX + 30)
    private val longDetail = "나".repeat(ADDRESS_DETAIL_MAX + 30)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `길이 상한은 서버 AddressRequestDto 와 같다`() {
        assertEquals(150, ADDRESS_ROAD_MAX)
        assertEquals(100, ADDRESS_DETAIL_MAX)
    }

    @Test fun `주문서에서 긴 주소를 넣어도 서버가 받는 길이로 저장한다`() = runTest(dispatcher) {
        val server = Addresses()
        val vm = CheckoutViewModel(
            offlineCart(listOf(CartItemEntity(5, 1, "계란", 19_990, 1))), Orders(), StoreSelection(),
            { LatLng(35.9, 128.6) }, FakeProductRepository(), server,
        )
        advanceUntilIdle()
        vm.openStep(CheckoutStep.AddressEdit)
        vm.addAddressAndChoose("41000", longRoad, longDetail)
        advanceUntilIdle()
        assertEquals(ADDRESS_ROAD_MAX, server.added.single().roadAddress.length)
        assertEquals(ADDRESS_DETAIL_MAX, server.added.single().detail!!.length)
    }

    @Test fun `소분 주문서의 배송지 고르기도 같은 길이로 저장한다`() = runTest(dispatcher) {
        val server = Addresses()
        val picker = AddressPicker(server, this)
        picker.add("41000", longRoad, longDetail, "집")
        advanceUntilIdle()
        assertEquals(ADDRESS_ROAD_MAX, server.added.single().roadAddress.length)
        assertEquals(ADDRESS_DETAIL_MAX, server.added.single().detail!!.length)
    }

    private class Orders : OrderRepository {
        override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> =
            Result.success(QuoteResponse(19_990, 1_999, 3_500, 25_489, true, null))
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> = Result.success(1)
        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = Result.success(emptyList())
        override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> = Result.failure(UnsupportedOperationException())
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = Result.success(Unit)
    }
}
