package com.bigcart.customer

import com.bigcart.core.fcm.FcmEvent
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.fcm.FcmType
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.fake.FakeGroupBuyData.withMine
import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.ui.groupbuy.GroupBuyConfirm
import com.bigcart.customer.ui.groupbuy.GroupBuyPage
import com.bigcart.customer.ui.groupbuy.GroupBuyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** 소분 구매 탭을 열어 둔 채로 다른 폰에서 방이 바뀌면 새로 고치지 않아도 바뀐다. */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupBuyRefreshTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val repo = OtherPhones()
    private fun vm() = GroupBuyViewModel(repo, StoreSelection(), offlineCart())
    private val GroupBuyViewModel.shown get() = rooms.value!!.single().items.single()
    private fun roomChanged() = FcmEventBus.publish(FcmEvent(FcmType.SPLIT_ROOM_CHANGED, orderId = null, title = null, body = null, roomId = 1))

    @Test fun `열어 둔 동안 다른 사람이 참여하면 다음 주기에 모인 수량이 바뀐다`() = runTest(dispatcher) {
        val vm = vm()
        vm.refreshRooms(); advanceUntilIdle()
        assertEquals(4, vm.shown.collectedCount)

        val visible = launch { vm.refreshWhileVisible() }
        repo.othersTake(1)
        advanceTimeBy(9_999); runCurrent()
        assertEquals(4, vm.shown.collectedCount)
        advanceTimeBy(1); runCurrent()
        assertEquals(5, vm.shown.collectedCount)
        visible.cancel()
    }

    @Test fun `방이 바뀌었다는 신호가 오면 주기를 기다리지 않고 바뀐다`() = runTest(dispatcher) {
        val vm = vm()
        vm.refreshRooms(); advanceUntilIdle()
        val visible = launch { vm.refreshWhileVisible() }
        runCurrent()
        repo.othersTake(1)
        roomChanged(); runCurrent()
        assertEquals(5, vm.shown.collectedCount)
        visible.cancel()
    }

    @Test fun `화면이 가려지면 주기가 지나거나 신호가 와도 받지 않는다`() = runTest(dispatcher) {
        val vm = vm()
        vm.refreshRooms(); advanceUntilIdle()
        val visible = launch { vm.refreshWhileVisible() }
        runCurrent()
        visible.cancel()
        repo.othersTake(1)
        roomChanged()
        advanceTimeBy(60_000); runCurrent()
        assertEquals(4, vm.shown.collectedCount)
    }

    /** 수량을 바꾸기 전에 보낸 목록 요청의 응답이 가장 늦게 와도 새 수량이 남아야 한다. */
    @Test fun `받던 목록이 늦게 와도 내가 바꾼 수량이 되돌아가지 않는다`() = runTest(dispatcher) {
        repo.server = repo.server.withMine(9001, 2)
        val vm = vm()
        vm.refreshRooms(); advanceUntilIdle()
        vm.openEditQuantity(vm.rooms.value!!.single())
        vm.setQuantity(9001, 4)

        repo.responseMs = 3_000
        vm.refreshRooms(); runCurrent()
        repo.responseMs = 0
        vm.ask(GroupBuyConfirm.EditQuantity)
        vm.confirmed(); advanceUntilIdle()
        assertEquals(GroupBuyPage.Detail(1), vm.state.value.page)
        assertEquals(4, vm.shown.myQuantity)
    }

    /** 확인 창의 "8개로 수정해요"가 저절로 5개로 바뀌면 확인한 것과 다른 수량으로 수정된다. */
    @Test fun `수정을 확인하는 사이 남은 수량이 줄면 수량을 낮추고 확인 창을 닫는다`() = runTest(dispatcher) {
        repo.server = repo.server.withMine(9001, 2)
        val vm = vm()
        vm.refreshRooms(); advanceUntilIdle()
        vm.openEditQuantity(vm.rooms.value!!.single())
        vm.setQuantity(9001, 8); advanceUntilIdle()
        vm.ask(GroupBuyConfirm.EditQuantity)

        val visible = launch { vm.refreshWhileVisible() }
        repo.othersTake(3)
        advanceTimeBy(10_000); runCurrent()
        assertEquals(mapOf(9001L to 5), vm.state.value.quantities)
        assertNull(vm.state.value.confirm)
        visible.cancel()
    }

    /** 다른 폰에서 바꾼 [server] 는 목록을 다시 받아야 이 폰의 [rooms] 에 보인다. 라면 12개 중 4개가 모인 방 하나만 있다. */
    private class OtherPhones : GroupBuyRepository by FakeGroupBuyRepository({}) {
        var server: SplitRoom = FakeGroupBuyData.ramenRoom
        /** 서버가 목록을 읽은 뒤 이 폰에 닿기까지 걸리는 시간. */
        var responseMs = 0L
        override val rooms = MutableStateFlow<List<SplitRoom>?>(null)

        fun othersTake(count: Int) {
            server = server.copy(items = server.items.map { it.copy(collectedCount = it.collectedCount + count) })
        }

        override suspend fun refreshRooms(): Result<Unit> {
            val response = listOf(server)
            delay(responseMs)
            rooms.value = response
            return Result.success(Unit)
        }

        override suspend fun changeMyQuantity(roomId: Long, quantities: Map<Long, Int>): Result<SplitRoom> {
            server = FakeGroupBuyData.ramenRoom.withMine(9001, quantities.getValue(9001))
            rooms.value = listOf(server)
            return Result.success(server)
        }
    }
}
