package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.AddressDto
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.fake.FakeProductRepository
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.toSavedAddress
import com.bigcart.customer.ui.groupbuy.SmallCheckoutViewModel
import com.bigcart.customer.ui.order.ADDRESS_NOT_FOUND
import com.bigcart.customer.ui.order.CheckoutStep
import com.bigcart.customer.ui.order.ZONECODE_INVALID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 소액 주문서: 배송지를 고르고 그 좌표로 금액·배송 가능 여부를 받아야 결제할 수 있다. */
@OptIn(ExperimentalCoroutinesApi::class)
class SmallCheckoutTest {
    private val dispatcher = StandardTestDispatcher()
    private val home = AddressDto(1, "집", "41585", "대구 북구 가상로 1", "101호", isDefault = true)
    private val far = AddressDto(2, "본가", "03925", "서울 마포구 가상로 2")

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    /** 서울 좌표면 배송할 수 없다고 답하는 서버. 결제 요청의 주소와 좌표를 기록한다. */
    private class Server(private val fake: FakeGroupBuyRepository) : GroupBuyRepository by fake {
        var placed: Pair<String, LatLng>? = null
        var failWith: ApiErrorCode? = null
        override suspend fun quote(roomId: Long, quantities: Map<Long, Int>, at: LatLng?): Result<SplitQuote> =
            fake.quote(roomId, quantities, at).map { if (at != null && at.latitude > 37) it.copy(deliveryAvailable = false) else it }
        override suspend fun placeSmallOrder(address: String, at: LatLng): Result<Long> {
            failWith?.let { return Result.failure(ApiException(it)) }
            placed = address to at
            return fake.placeSmallOrder(address, at)
        }
    }

    private val ramen3 = mapOf(FakeGroupBuyData.ramen.id to 3)
    private val server = Server(FakeGroupBuyRepository(FakeProductRepository(), {}))

    private suspend fun TestScope.vm(vararg saved: AddressDto): SmallCheckoutViewModel {
        server.putSmallCart(1, ramen3).getOrThrow()
        return SmallCheckoutViewModel(server, Addresses(*saved)) { address ->
            when {
                address.startsWith("서울") -> LatLng(37.5, 127.0)
                address.startsWith("대구") -> LatLng(35.9, 128.6)
                else -> null
            }
        }.also { advanceUntilIdle() }
    }

    @Test fun `기본 배송지로 바로 결제할 수 있고 시간은 고르지 않는다`() = runTest(dispatcher) {
        val vm = vm(home, far)
        assertEquals(1L, vm.state.value.selected?.id)
        assertEquals(FakeGroupBuyData.quote(FakeGroupBuyData.ramenRoom, ramen3), vm.state.value.quote)
        vm.place(); vm.place()
        advanceUntilIdle()
        assertNotNull(vm.state.value.placedOrderId)
        assertEquals("대구 북구 가상로 1 101호" to LatLng(35.9, 128.6), server.placed)
        assertNull(server.smallCart.value)
    }

    @Test fun `먼 배송지로 바꾸면 결제하지 않고 다시 가까운 곳으로 바꾸면 된다`() = runTest(dispatcher) {
        val vm = vm(home, far)
        vm.openStep(CheckoutStep.AddressList)
        vm.choose(far.toSavedAddress()); advanceUntilIdle()
        assertEquals(CheckoutStep.Form, vm.state.value.step)
        assertEquals(false, vm.state.value.quote?.deliveryAvailable)
        vm.place(); advanceUntilIdle()
        assertNull(server.placed)
        vm.choose(home.toSavedAddress()); vm.place() // 새 금액이 오기 전에는 결제하지 않는다
        assertNull(server.placed)
        advanceUntilIdle()
        vm.place(); advanceUntilIdle()
        assertNotNull(server.placed)
    }

    @Test fun `배송지가 없으면 새로 저장해서 고른다`() = runTest(dispatcher) {
        val vm = vm()
        assertNull(vm.state.value.selected)
        vm.place(); advanceUntilIdle()
        assertNull(server.placed)
        vm.openStep(CheckoutStep.AddressEdit)
        vm.addAndChoose("4158", "대구 북구 가상로 3", "", "")
        assertEquals(ZONECODE_INVALID, vm.state.value.addressError)
        vm.addAndChoose("41585", "대구 북구 가상로 3", "", ""); advanceUntilIdle()
        assertEquals("대구 북구 가상로 3", vm.state.value.selected?.full)
        assertEquals("새 배송지", vm.state.value.selected?.label)
        assertNotNull(vm.state.value.quote)
    }

    @Test fun `고른 배송지를 지우면 남은 기본 배송지로 바꾼다`() = runTest(dispatcher) {
        val vm = vm(home, far)
        vm.delete(home.toSavedAddress()); advanceUntilIdle()
        assertEquals(2L, vm.state.value.selected?.id)
        vm.delete(vm.state.value.selected!!); advanceUntilIdle()
        assertNull(vm.state.value.selected)
        assertNull(vm.state.value.point)
        assertTrue(vm.state.value.addresses!!.isEmpty())
    }

    @Test fun `좌표를 못 찾거나 서버가 거절하면 이유를 보여 준다`() = runTest(dispatcher) {
        val vm = vm(home.copy(roadAddress = "없는 길 1"))
        assertEquals(ADDRESS_NOT_FOUND, vm.state.value.error)
        vm.choose(home.toSavedAddress()); advanceUntilIdle()
        assertNull(vm.state.value.error)
        server.failWith = ApiErrorCode.SPLIT_ALREADY_JOINED
        vm.place(); advanceUntilIdle()
        assertEquals(ApiErrorCode.SPLIT_ALREADY_JOINED.message, vm.state.value.error)
        assertNull(vm.state.value.placedOrderId)
    }
}
