package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.api.OrderApi
import com.bigcart.core.network.api.SplitRoomApi
import com.bigcart.core.network.dto.AddressDto
import com.bigcart.core.network.dto.CreateOrderResponse
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.SplitItemRequest
import com.bigcart.core.network.dto.SplitProductDto
import com.bigcart.core.network.dto.SplitQuoteItemDto
import com.bigcart.core.network.dto.SplitQuoteRequest
import com.bigcart.core.network.dto.SplitQuoteResponse
import com.bigcart.core.network.dto.SplitRoomDto
import com.bigcart.core.network.dto.SplitRoomProductDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.core.network.dto.SplitStoreDto
import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.remote.RemoteGroupBuyRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.groupbuy.SmallCheckoutViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * 소분 방에 참여할 때 화면에 보이던 결제 금액을 서버에 함께 보내고,
 * 금액이 바뀌었다는 답(ORDER_AMOUNT_CHANGED)을 받으면 금액을 다시 받아 보여 준 뒤 다시 눌러야 참여되는지.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SmallCheckoutAmountTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val point = LatLng(35.9, 128.6)
    private val home = AddressDto(1, "집", "41500", "대구 북구 예시로 24", "302호", isDefault = true)
    private fun ramen(quantity: Int) = mapOf(9001L to quantity)

    /**
     * 금액 설정이 바뀌는 서버 흉내. [surcharge] 만큼 배달비가 올라 금액 확인이 달라지고, 참여 요청의 본 금액이 지금 금액과 다르면 거절한다.
     * [expected] 에는 참여 요청마다 받은 본 금액을 적어 둔다.
     */
    private class Repriced(private val inner: FakeGroupBuyRepository) : GroupBuyRepository by inner {
        var surcharge = 0
        val expected = mutableListOf<Int?>()
        private fun SplitQuote.now() = copy(deliveryFee = deliveryFee + surcharge, total = total + surcharge)
        override suspend fun quote(roomId: Long, quantities: Map<Long, Int>, point: LatLng?) = inner.quote(roomId, quantities, point).map { it.now() }
        override suspend fun placeSmallOrder(address: String, point: LatLng, expectedAmount: Int?): Result<Long> {
            expected += expectedAmount
            val current = inner.smallCart.value!!.quote.now().total
            return if (expectedAmount != null && expectedAmount != current) Result.failure(ApiException(ApiErrorCode.ORDER_AMOUNT_CHANGED))
            else inner.placeSmallOrder(address, point)
        }
    }

    @Test fun `결제할 때 화면에 보이던 결제 금액을 함께 보낸다`() = runTest(dispatcher) {
        val repo = Repriced(FakeGroupBuyRepository({}))
        repo.putSmallCart(1, ramen(3)).getOrThrow()
        val vm = SmallCheckoutViewModel(repo, Addresses(home)) { point }
        advanceUntilIdle()
        // 2,100 × 3 = 6,300, 수수료 700, 배달비 3,500
        assertEquals(10_500, vm.state.value.quote!!.total)

        vm.place(); advanceUntilIdle()
        assertEquals(listOf<Int?>(10_500), repo.expected)
        assertNotNull(vm.state.value.placedOrderId)
    }

    @Test fun `금액이 바뀌었다고 하면 금액을 다시 받아 보여 주고 다시 눌러야 참여된다`() = runTest(dispatcher) {
        val repo = Repriced(FakeGroupBuyRepository({}))
        repo.putSmallCart(1, ramen(3)).getOrThrow()
        val vm = SmallCheckoutViewModel(repo, Addresses(home)) { point }
        val notices = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messages.collect { notices += it } }
        advanceUntilIdle()
        assertEquals(10_500, vm.state.value.quote!!.total)

        // 주문서를 보는 사이 배달비 할증이 켜졌다.
        repo.surcharge = 1_000
        vm.place(); advanceUntilIdle()
        assertEquals(listOf<Int?>(10_500), repo.expected)
        assertNull(vm.state.value.placedOrderId)
        assertEquals(listOf(ApiErrorCode.ORDER_AMOUNT_CHANGED.message), notices)
        assertEquals(11_500, vm.state.value.quote!!.total)
        assertEquals(4_500, vm.state.value.quote!!.deliveryFee)
        assertFalse(vm.state.value.placing)
        assertTrue(vm.state.value.canPay)
        // 참여되지 않았고 담아 둔 것은 그대로다.
        assertEquals(0, repo.room(1).getOrThrow().myQuantity)
        assertNotNull(repo.smallCart.value)

        // 바뀐 금액을 보고 다시 누르면 그 금액으로 참여한다.
        vm.place(); advanceUntilIdle()
        assertEquals(listOf<Int?>(10_500, 11_500), repo.expected)
        assertNotNull(vm.state.value.placedOrderId)
        assertEquals(3, repo.room(1).getOrThrow().myQuantity)
    }

    @Test fun `가짜 저장소도 서버처럼 본 금액이 다르면 참여시키지 않는다`() = runTest(dispatcher) {
        val repo = FakeGroupBuyRepository({})
        val item = repo.putSmallCart(1, ramen(3)).getOrThrow()

        val failure = repo.placeSmallOrder(home.roadAddress, point, item.quote.total + 100).exceptionOrNull() as ApiException
        assertEquals(ApiErrorCode.ORDER_AMOUNT_CHANGED, failure.code)
        assertEquals(0, repo.room(1).getOrThrow().myQuantity)
        assertNotNull(repo.smallCart.value)

        repo.placeSmallOrder(home.roadAddress, point, item.quote.total).getOrThrow()
        assertEquals(3, repo.room(1).getOrThrow().myQuantity)
    }

    private inline fun <reified T> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ -> error("부르지 않아야 함: ${m.name}") } as T

    @Test fun `실제 저장소는 본 금액을 참여 요청에 싣는다`() = runTest(dispatcher) {
        val room = SplitRoomDto(
            id = 1, title = "참치 나눠요", status = SplitRoomStatus.OPEN, store = SplitStoreDto(1, "코스트코 대구점"),
            products = listOf(SplitRoomProductDto(SplitProductDto(134, "동원EPA 참치150g x 10", "150g x 10", null, 23_990, 10, 2_400), collectedCount = 4)),
            memberCount = 3, deliveryFee = 3_500, deliveryDate = "2026-12-26", closesAt = "2026-12-26T00:00:00", isHost = false,
        )
        val sent = mutableListOf<JoinSplitRoomRequest>()
        val api = object : SplitRoomApi by unused() {
            override suspend fun getRoom(roomId: Long) = room
            override suspend fun quote(roomId: Long, body: SplitQuoteRequest) =
                SplitQuoteResponse(listOf(SplitQuoteItemDto(134, 3, 2_400, 7_200)), itemsAmount = 7_200, serviceFee = 800, deliveryFee = 3_500, totalAmount = 11_500)
            override suspend fun join(roomId: Long, body: JoinSplitRoomRequest): CreateOrderResponse {
                sent += body
                return CreateOrderResponse(51)
            }
        }
        val repo = RemoteGroupBuyRepository(api, unused<OrderApi>(), unused<ProductRepository>(), MutableStateFlow(1L), backgroundScope)
        val item = repo.putSmallCart(1, mapOf(134L to 3)).getOrThrow()

        assertEquals(51L, repo.placeSmallOrder("대구 북구 가상로 1", point, item.quote.total).getOrThrow())
        assertEquals(listOf(JoinSplitRoomRequest(listOf(SplitItemRequest(134, 3)), "대구 북구 가상로 1", 35.9, 128.6, expectedAmount = 11_500)), sent)
    }
}
