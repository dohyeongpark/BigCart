package com.bigcart.shopper

import androidx.lifecycle.SavedStateHandle
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.fake.FakeShopperRepository
import com.bigcart.shopper.data.fake.FakeSplitDeliveryRepository
import com.bigcart.shopper.data.remote.RemoteSplitDeliveryRepository
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.data.repository.SplitDelivery
import com.bigcart.shopper.ui.main.SplitDeliveryViewModel
import com.bigcart.shopper.ui.order.ShopperOrderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * 서버는 끝난(배달 완료·취소) 주문의 고객 전화번호·요청 사항을 주지 않고 주소는 동네까지만 준다(2026-12-28).
 * 가짜 서버가 같은 규칙을 흉내 내는지, 그런 응답을 받아도 주문 화면과 소분 배달 목록이 이어지는지 본다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FinishedOrderCustomerInfoTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun orderVm(id: Long) = ShopperOrderViewModel(SavedStateHandle(mapOf("orderId" to id)), FakeShopperRepository())
    private fun ShopperOrderViewModel.order(): ShopperOrderDetailDto = (state.value as UiState.Success).data

    @Test fun `문 앞 배달을 마치면 전화번호와 요청 사항이 없고 주소는 동네까지만 남는다`() = runTest(dispatcher) {
        val vm = orderVm(1018)
        vm.load(); advanceUntilIdle()
        assertEquals("010-0000-0000", vm.order().customerPhone)
        assertEquals("경비실에 맡겨 주세요", vm.order().requestNote)
        assertEquals("대구 중구 동인동 ○○오피스텔 805호", vm.order().address)

        vm.doorDelivered(ByteArray(8)); advanceUntilIdle()
        assertEquals(OrderStatus.COMPLETED, vm.order().status)
        assertNull(vm.order().customerPhone)
        assertNull(vm.order().requestNote)
        assertEquals("대구 중구 동인동", vm.order().address)
    }

    @Test fun `전 품목이 품절돼 취소되면 전화번호가 없고 주소는 동네까지만 남는다`() = runTest(dispatcher) {
        val vm = orderVm(1024)
        vm.load(); advanceUntilIdle()
        assertNotNull(vm.order().customerPhone)

        vm.order().items.filter { it.status != ItemStatus.SOLD_OUT }.forEach { vm.soldOut(it.orderItemId); advanceUntilIdle() }
        assertEquals(OrderStatus.CANCELED, vm.order().status)
        assertNull(vm.order().customerPhone)
        assertEquals("대구 수성구 ○○로", vm.order().address)
    }

    @Test fun `소분 배달에서 마친 배송지는 동네까지만 남고 다음 배송지는 전체 주소로 이어진다`() = runTest(dispatcher) {
        val vm = SplitDeliveryViewModel(FakeSplitDeliveryRepository())
        vm.load(); advanceUntilIdle()
        vm.depart(1); advanceUntilIdle()
        vm.doorDelivered(1, 5002, ByteArray(1)); advanceUntilIdle()

        val room = (vm.state.value as UiState.Success<List<SplitDelivery>>).data.first { it.roomId == 1L }
        assertEquals(listOf(5002L, 5001L, 5003L), room.stops.map { it.orderId })
        val done = room.stops.first()
        assertEquals(true, done.delivered)
        assertEquals("대구 북구 ○○로", done.address)
        assertNull(done.distanceFromStoreM)
        val next = room.currentStop
        assertEquals(5001L, next?.orderId)
        assertEquals("대구 북구 침산동 ○○아파트 101동", next?.address)
        assertNotNull(next?.distanceFromStoreM)
    }

    /** 배달 순서는 서버가 준 순서를 그대로 쓴다. 마친 배송지는 거리가 없어도 제자리에 남는다. */
    @Test fun `서버가 마친 배송지의 거리를 주지 않아도 배달 순서가 바뀌지 않는다`() = runTest(dispatcher) {
        val order = FakeShopperData.splitOrder(OrderStatus.DELIVERING)
        val repo = RemoteSplitDeliveryRepository(object : ShopperRepository by FakeShopperRepository() {
            override suspend fun getMyOrders() = Result.success(listOf(FakeShopperData.summary(order)))
        })

        val room = repo.getDeliveries().getOrThrow().single()
        assertEquals(listOf(5001L, 5002L, 5003L), room.stops.map { it.orderId })
        assertEquals(listOf(true, false, false), room.stops.map { it.delivered })
        assertEquals("대구 북구 침산동", room.stops.first().address)
        assertNull(room.stops.first().distanceFromStoreM)
        assertEquals(5002L, room.currentStop?.orderId)
        assertEquals("대구 북구 ○○로 24, 302호", room.currentStop?.address)
    }
}
