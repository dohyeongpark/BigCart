package com.bigcart.shopper

import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.OrderStatus
import com.bigcart.shopper.data.fake.FakeSplitDeliveryRepository
import com.bigcart.shopper.data.repository.SplitDelivery
import com.bigcart.shopper.ui.main.SplitDeliveryViewModel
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

/** 소분 구매 배달: 출발하면 매장에서 가까운 순으로 한 곳씩 진행한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class SplitDeliveryTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun SplitDeliveryViewModel.rooms() = (state.value as UiState.Success<List<SplitDelivery>>).data
    private fun SplitDeliveryViewModel.ramen() = rooms().first { it.roomId == 1L }

    @Test fun `출발하면 매장에서 가까운 순으로 정렬되고 첫 곳부터 배달한다`() = runTest(dispatcher) {
        val vm = SplitDeliveryViewModel(FakeSplitDeliveryRepository())
        vm.load(); advanceUntilIdle()
        assertNull(vm.ramen().currentStop)
        assertEquals(listOf(5001L, 5002L, 5003L), vm.ramen().stops.map { it.orderId })

        vm.depart(1); advanceUntilIdle()
        assertEquals(OrderStatus.DELIVERING, vm.ramen().status)
        assertEquals(listOf(5002L, 5001L, 5003L), vm.ramen().stops.map { it.orderId })
        assertEquals(vm.ramen().stops.mapNotNull { it.distanceFromStoreM }.sorted(), vm.ramen().stops.map { it.distanceFromStoreM })
        assertEquals(5002L, vm.ramen().currentStop?.orderId)
    }

    @Test fun `한 곳을 인증하면 다음 곳으로 넘어가고 모두 마치면 목록에서 빠진다`() = runTest(dispatcher) {
        val vm = SplitDeliveryViewModel(FakeSplitDeliveryRepository())
        vm.load(); advanceUntilIdle()
        vm.depart(1); advanceUntilIdle()
        for (id in listOf(5002L, 5001L, 5003L)) {
            assertEquals(id, vm.ramen().currentStop?.orderId)
            vm.doorDelivered(1, id, ByteArray(1)); advanceUntilIdle()
        }
        assertEquals(listOf(2L), vm.rooms().map { it.roomId })
        vm.load(); advanceUntilIdle()
        assertEquals(listOf(2L), vm.rooms().map { it.roomId })
    }

    @Test fun `출발 버튼을 연달아 눌러도 한 번만 처리한다`() = runTest(dispatcher) {
        val vm = SplitDeliveryViewModel(FakeSplitDeliveryRepository())
        vm.load(); advanceUntilIdle()
        vm.depart(1); vm.depart(1); advanceUntilIdle()
        assertEquals(OrderStatus.DELIVERING, vm.ramen().status)
        assertNull(vm.busyRoomId.value)
    }
}
