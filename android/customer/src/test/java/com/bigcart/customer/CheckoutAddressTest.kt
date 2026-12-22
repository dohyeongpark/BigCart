package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.dto.AddressDto
import com.bigcart.core.network.dto.AddressRequest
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
import com.bigcart.customer.ui.order.CheckoutStep
import com.bigcart.customer.ui.order.CheckoutViewModel
import com.bigcart.customer.ui.order.ZONECODE_INVALID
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 주문서의 배송지 목록: 서버 값 표시, 추가·삭제·기본 지정과 실패 처리. */
@OptIn(ExperimentalCoroutinesApi::class)
class CheckoutAddressTest {
    private val dispatcher = StandardTestDispatcher()
    private val home = AddressDto(1, "집", "41585", "대구 북구 가상로 1", "101호", "민지", "010-0000-0002", isDefault = true)
    private val work = AddressDto(2, "직장", "41068", "대구 동구 가상로 2")

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val orders = Orders()
    private fun vm(server: Addresses) =
        CheckoutViewModel(offlineCart(listOf(CartItemEntity(5, 1, "계란", 19_990, 1))), orders, StoreSelection(), { LatLng(35.9, 128.6) }, FakeProductRepository(), server)

    private val CheckoutViewModel.s get() = state.value

    @Test fun `열면 서버의 기본 배송지가 받는 사람과 함께 미리 골라진다`() = runTest(dispatcher) {
        val vm = vm(Addresses(work, home)); advanceUntilIdle()
        assertEquals(1L, vm.s.selectedAddress!!.id)
        assertEquals("대구 북구 가상로 1 101호", vm.s.address)
        assertEquals("민지 · 010-0000-0002", vm.s.selectedAddress!!.recipient)
        assertEquals(listOf(1L, 2L), vm.s.savedAddresses!!.map { it.id })
    }

    @Test fun `저장된 배송지가 없으면 주소를 비워 둔다`() = runTest(dispatcher) {
        val vm = vm(Addresses()); advanceUntilIdle()
        assertEquals("", vm.s.address)
        assertTrue(vm.s.savedAddresses!!.isEmpty())
    }

    @Test fun `목록을 못 불러오면 이유를 보여 주고 다시 열면 불러온다`() = runTest(dispatcher) {
        val server = Addresses(home).apply { failWith = ApiErrorCode.NETWORK }
        val vm = vm(server); advanceUntilIdle()
        assertNull(vm.s.savedAddresses)
        assertEquals(ApiErrorCode.NETWORK.message, vm.s.addressError)

        server.failWith = null
        vm.openAddressSheet(); advanceUntilIdle()
        assertNull(vm.s.addressError)
        assertEquals("대구 북구 가상로 1 101호", vm.s.address)
    }

    @Test fun `새 배송지는 서버에 저장한 뒤 그 주소로 주문한다`() = runTest(dispatcher) {
        val server = Addresses(home)
        val vm = vm(server); advanceUntilIdle()
        vm.openStep(CheckoutStep.AddressEdit)
        vm.addAddressAndChoose(" 41000 ", " 대구 동구 가상로 9 ", " 202호 ")
        vm.addAddressAndChoose("41000", "대구 동구 가상로 9", "202호")
        advanceUntilIdle()
        assertEquals(listOf(AddressRequest("새 배송지", "41000", "대구 동구 가상로 9", "202호")), server.added)
        assertEquals(CheckoutStep.Form, vm.s.step)
        assertEquals("대구 동구 가상로 9 202호", vm.s.address)
        assertEquals("대구 동구 가상로 9 202호", orders.lastQuote!!.address)
        assertEquals(2, vm.s.savedAddresses!!.size)
        assertFalse(vm.s.addressBusy)
    }

    @Test fun `이미 저장한 주소를 다시 입력하면 더하지 않고 그것을 고른다`() = runTest(dispatcher) {
        val server = Addresses(home, work)
        val vm = vm(server); advanceUntilIdle()
        vm.openStep(CheckoutStep.AddressEdit)
        vm.addAddressAndChoose("41068", "대구 동구 가상로 2", ""); advanceUntilIdle()
        assertTrue(server.added.isEmpty())
        assertEquals(2L, vm.s.selectedAddress!!.id)
    }

    @Test fun `적은 이름으로 저장하고 20자까지만 보낸다`() = runTest(dispatcher) {
        val server = Addresses(home)
        val vm = vm(server); advanceUntilIdle()
        vm.addAddressAndChoose("41000", "대구 동구 가상로 9", "", " 부모님 댁 "); advanceUntilIdle()
        vm.addAddressAndChoose("41000", "대구 동구 가상로 10", "", "가".repeat(25)); advanceUntilIdle()
        assertEquals(listOf("부모님 댁", "가".repeat(20)), server.added.map { it.label })
    }

    @Test fun `같은 주소라도 이름을 다르게 적으면 새로 저장한다`() = runTest(dispatcher) {
        val server = Addresses(home, work)
        val vm = vm(server); advanceUntilIdle()
        vm.addAddressAndChoose("41068", "대구 동구 가상로 2", "", "직장"); advanceUntilIdle()
        assertTrue(server.added.isEmpty())
        vm.addAddressAndChoose("41068", "대구 동구 가상로 2", "", "회사"); advanceUntilIdle()
        assertEquals(listOf("회사"), server.added.map { it.label })
    }

    @Test fun `10개가 차 있으면 입력 화면에 남아 이유를 보여 주고 주소는 그대로다`() = runTest(dispatcher) {
        val server = Addresses(home)
        val vm = vm(server); advanceUntilIdle()
        vm.openStep(CheckoutStep.AddressEdit)
        server.failWith = ApiErrorCode.ADDRESS_LIMIT_EXCEEDED
        vm.addAddressAndChoose("41000", "대구 동구 가상로 9", ""); advanceUntilIdle()
        assertEquals(CheckoutStep.AddressEdit, vm.s.step)
        assertEquals(ApiErrorCode.ADDRESS_LIMIT_EXCEEDED.message, vm.s.error)
        assertEquals(1L, vm.s.selectedAddress!!.id)
        assertFalse(vm.s.addressBusy)
    }

    @Test fun `우편번호가 5자리 숫자가 아니면 보내지 않는다`() = runTest(dispatcher) {
        val server = Addresses()
        val vm = vm(server); advanceUntilIdle()
        for (zone in listOf("", "4158", "4158a")) {
            vm.addAddressAndChoose(zone, "대구 동구 가상로 9", ""); advanceUntilIdle()
            assertEquals(ZONECODE_INVALID, vm.s.error)
        }
        assertTrue(server.added.isEmpty())
    }

    @Test fun `저장하는 동안 뒤로 가면 저장만 하고 주문서 주소는 바꾸지 않는다`() = runTest(dispatcher) {
        val server = Addresses(home)
        val vm = vm(server); advanceUntilIdle()
        server.beforeAdd = { delay(1_000) }
        vm.openStep(CheckoutStep.AddressEdit)
        vm.addAddressAndChoose("41000", "대구 동구 가상로 9", "")
        vm.backStep(); advanceUntilIdle()
        assertEquals(CheckoutStep.AddressList, vm.s.step)
        assertEquals(1L, vm.s.selectedAddress!!.id)
        assertEquals(2, vm.s.savedAddresses!!.size)
    }

    @Test fun `새 배송지에서 난 오류는 뒤로 가면 주문서에 남지 않는다`() = runTest(dispatcher) {
        val server = Addresses(home)
        val vm = vm(server); advanceUntilIdle()
        vm.openStep(CheckoutStep.AddressEdit)
        vm.addAddressAndChoose("", "대구 동구 가상로 9", "")
        vm.backStep()
        assertNull(vm.s.error)

        server.beforeAdd = { delay(1_000) }
        server.failWith = ApiErrorCode.ADDRESS_LIMIT_EXCEEDED
        vm.openStep(CheckoutStep.AddressEdit)
        vm.addAddressAndChoose("41000", "대구 동구 가상로 9", "")
        vm.backStep(); advanceUntilIdle()
        assertNull(vm.s.error)
        assertEquals(ApiErrorCode.ADDRESS_LIMIT_EXCEEDED.message, vm.s.addressError)
    }

    @Test fun `기본으로 지정하면 목록 순서와 표시가 서버 값으로 바뀌고 고른 주소는 그대로다`() = runTest(dispatcher) {
        val vm = vm(Addresses(home, work)); advanceUntilIdle()
        vm.setDefaultAddress(vm.s.savedAddresses!!.last()); advanceUntilIdle()
        assertEquals(listOf(2L, 1L), vm.s.savedAddresses!!.map { it.id })
        assertEquals(1L, vm.s.selectedAddress!!.id)
        assertFalse(vm.s.selectedAddress!!.isDefault)
    }

    @Test fun `고른 배송지를 지우면 새 기본 배송지로 바뀌고 견적을 다시 받는다`() = runTest(dispatcher) {
        val vm = vm(Addresses(home, work)); advanceUntilIdle()
        vm.deleteAddress(vm.s.savedAddresses!!.first()); advanceUntilIdle()
        assertEquals(2L, vm.s.selectedAddress!!.id)
        assertEquals("대구 동구 가상로 2", orders.lastQuote!!.address)
    }

    @Test fun `마지막 배송지를 지우면 주소가 비고 배송 불가 표시도 남지 않는다`() = runTest(dispatcher) {
        orders.unavailable = true
        val vm = vm(Addresses(home)); advanceUntilIdle()
        vm.chooseAddress(vm.s.savedAddresses!!.first()); advanceUntilIdle()
        assertEquals(false, vm.s.quote!!.deliveryAvailable)
        vm.deleteAddress(vm.s.savedAddresses!!.first()); advanceUntilIdle()
        assertEquals("", vm.s.address)
        assertNull(vm.s.selectedAddress)
        assertEquals(true, vm.s.quote!!.deliveryAvailable)
    }

    @Test fun `고르지 않은 배송지를 지우면 고른 주소와 배송 시간은 그대로다`() = runTest(dispatcher) {
        val vm = vm(Addresses(home, work)); advanceUntilIdle()
        val date = vm.now().toLocalDate().plusDays(1)
        vm.selectDate(date)
        vm.deleteAddress(vm.s.savedAddresses!!.last()); advanceUntilIdle()
        assertEquals(listOf(1L), vm.s.savedAddresses!!.map { it.id })
        assertEquals(1L, vm.s.selectedAddress!!.id)
        assertEquals(date, vm.s.deliveryDate)
    }

    @Test fun `삭제에 실패하면 목록을 그대로 두고 이유를 보여 준다`() = runTest(dispatcher) {
        val server = Addresses(home, work)
        val vm = vm(server); advanceUntilIdle()
        server.failWith = ApiErrorCode.NETWORK
        vm.deleteAddress(vm.s.savedAddresses!!.last()); advanceUntilIdle()
        assertEquals(2, vm.s.savedAddresses!!.size)
        assertEquals(ApiErrorCode.NETWORK.message, vm.s.addressError)
        assertFalse(vm.s.addressBusy)
    }

    /** 좌표가 있는 견적만 [unavailable] 을 따른다. */
    private class Orders : OrderRepository {
        var lastQuote: QuoteRequest? = null
        var unavailable = false
        override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> {
            lastQuote = request
            return Result.success(QuoteResponse(19_990, 1_999, 3_500, 25_489, request.latitude == null || !unavailable, null))
        }
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> = Result.success(1)
        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = Result.success(emptyList())
        override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> = Result.failure(UnsupportedOperationException())
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = Result.success(Unit)
    }
}
