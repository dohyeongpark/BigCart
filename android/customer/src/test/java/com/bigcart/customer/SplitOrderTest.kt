package com.bigcart.customer

import com.bigcart.core.fcm.FcmEvent
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.fcm.FcmType
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.designsystem.UiState
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.ui.groupbuy.SplitOrderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 참여한 소분 구매가 다 모이면 일반 주문과 같은 단계마다 알림이 온다. */
@OptIn(ExperimentalCoroutinesApi::class)
class SplitOrderTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val pushed = mutableListOf<FcmEvent>()
    private fun TestScope.repo() = FakeGroupBuyRepository({ pushed += it }).also { it.serverScope = backgroundScope }

    private suspend fun FakeGroupBuyRepository.join(quantity: Int) {
        putSmallCart(1, mapOf(9001L to quantity)).getOrThrow()
        placeSmallOrder("대구 북구 예시로 24", LatLng(35.9, 128.6)).getOrThrow()
    }

    private fun TestScope.step() { advanceTimeBy(FakeGroupBuyData.STEP_MS); runCurrent() }

    @Test fun fullRoomNotifiesEveryStep() = runTest(dispatcher) {
        val repo = repo()
        repo.join(8) // 4 + 8 = 12
        assertTrue(repo.room(1).getOrThrow().isFull)
        runCurrent()
        assertEquals("소분 방이 다 찼어요", pushed.single().title)
        // 다 찬 뒤에는 수량을 바꾸거나 나갈 수 없다.
        assertTrue(repo.changeMyQuantity(1, mapOf(9001L to 2)).isFailure)
        assertTrue(repo.leave(1).isFailure)

        val vm = SplitOrderViewModel(1, repo)
        vm.load(); runCurrent()
        assertEquals(OrderStatus.PLACED, (vm.state.value as UiState.Success).data.status)

        repeat(5) { step() }
        assertEquals(OrderStatus.progressSteps.size, pushed.size)
        repo.splitOrder(1).getOrThrow().let {
            assertEquals(OrderStatus.COMPLETED, it.status)
            assertEquals(ItemStatus.PICKED, it.items.single().status)
            assertEquals(8, it.items.single().quantity)
        }
        repeat(3) { step() }
        assertEquals(6, pushed.size)
    }

    /** 서버처럼 참여하면 바로 주문(접수)이 생기지만, 다 모이기 전에는 단계가 넘어가지 않는다. */
    @Test fun notFullRoomStaysPlaced() = runTest(dispatcher) {
        val repo = repo()
        repo.join(3)
        repeat(3) { step() }
        assertTrue(pushed.isEmpty())
        val order = repo.splitOrder(1).getOrThrow()
        assertEquals(OrderStatus.PLACED, order.status)
        assertEquals(7, order.splitRoom?.collectedCount)
    }

    /** 서버 알림에는 방 번호가 없다. 내 주문 번호만 맞아도 화면을 다시 불러온다. */
    @Test fun refreshesOnPushWithOnlyOrderId() = runTest(dispatcher) {
        val repo = repo()
        repo.join(3)
        val vm = SplitOrderViewModel(1, repo)
        vm.load(); runCurrent()
        val id = (vm.state.value as UiState.Success).data.id
        repo.changeMyQuantity(1, mapOf(9001L to 4)).getOrThrow()
        FcmEventBus.publish(FcmEvent(FcmType.ORDER_STATUS_CHANGED, id, "t", "b"))
        runCurrent()
        assertEquals(4, (vm.state.value as UiState.Success).data.items.single().quantity)
    }
}
