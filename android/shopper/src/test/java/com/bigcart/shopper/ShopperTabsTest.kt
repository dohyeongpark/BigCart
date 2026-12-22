package com.bigcart.shopper

import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.fake.FakeShopperRepository
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.ui.home.ShopperHomeViewModel
import com.bigcart.shopper.ui.settlement.SettlementViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 쇼퍼 탭 상단 종 버튼의 안 읽음 점과 정산 내역 화면. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShopperTabsTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private class Server(
        var notifications: Result<List<NotificationDto>> = Result.success(emptyList()),
        var ordersFail: Boolean = false,
        private val delegate: FakeShopperRepository = FakeShopperRepository(),
    ) : ShopperRepository by delegate {
        override suspend fun getNotifications() = notifications
        override suspend fun getMyOrders(): Result<List<ShopperOrderSummaryDto>> =
            if (ordersFail) Result.failure(ApiException(ApiErrorCode.INTERNAL_ERROR)) else delegate.getMyOrders()
    }

    private fun note(read: Boolean) = NotificationDto(1, "NOTICE", "제목", "내용", null, read, "2026-12-12T09:00:00")

    @Test fun `안 읽은 알림이 있을 때만 종에 점이 켜진다`() = runTest(dispatcher) {
        val server = Server(Result.success(listOf(note(read = true), note(read = false))))
        val vm = ShopperHomeViewModel(server)
        vm.loadUnread(); advanceUntilIdle()
        assertTrue(vm.hasUnread.value)

        // 못 받으면 이전 값을 둔다.
        server.notifications = Result.failure(ApiException(ApiErrorCode.INTERNAL_ERROR))
        vm.loadUnread(); advanceUntilIdle()
        assertTrue(vm.hasUnread.value)

        server.notifications = Result.success(listOf(note(read = true)))
        vm.loadUnread(); advanceUntilIdle()
        assertFalse(vm.hasUnread.value)
    }

    @Test fun `정산 내역은 완료한 주문만 보여 준다`() = runTest(dispatcher) {
        val vm = SettlementViewModel(Server())
        advanceUntilIdle()
        val orders = (vm.state.value as UiState.Success).data
        assertTrue(orders.isNotEmpty())
        assertEquals(setOf(OrderStatus.COMPLETED), orders.map { it.status }.toSet())
    }

    @Test fun `정산 내역을 못 받으면 오류를 보이고 다시 시도하면 채운다`() = runTest(dispatcher) {
        val server = Server(ordersFail = true)
        val vm = SettlementViewModel(server)
        advanceUntilIdle()
        assertTrue(vm.state.value is UiState.Error)
        server.ordersFail = false
        vm.load(); advanceUntilIdle()
        assertTrue(vm.state.value is UiState.Success)
    }
}
