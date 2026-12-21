package com.bigcart.customer

import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.customer.data.fake.FakeData
import com.bigcart.customer.data.fake.FakeOrderRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.ui.notification.NotificationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** SCRUM-20 알림 삭제, SCRUM-102 가짜 견적의 수수료 100원 단위 올림. */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationDeleteTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `지우면 목록에서 빠지고 서버에 요청한다`() = runTest(dispatcher) {
        val repo = Members(Result.success(Unit))
        val vm = NotificationViewModel(repo).also { advanceUntilIdle() }
        vm.delete(2)
        advanceUntilIdle()
        assertEquals(listOf(1L, 3L), ids(vm))
        assertEquals(listOf(2L), repo.deleted)
    }

    @Test fun `이미 지워진 알림(NOT_FOUND)도 목록에서 뺀다`() = runTest(dispatcher) {
        val vm = NotificationViewModel(Members(Result.failure(ApiException(ApiErrorCode.NOT_FOUND)))).also { advanceUntilIdle() }
        vm.delete(1)
        advanceUntilIdle()
        assertEquals(listOf(2L, 3L), ids(vm))
    }

    @Test fun `실패하면 제자리로 되돌리고 알린다`() = runTest(dispatcher) {
        val vm = NotificationViewModel(Members(Result.failure(ApiException(ApiErrorCode.NETWORK)))).also { advanceUntilIdle() }
        vm.delete(2)
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L, 3L), ids(vm))
        assertTrue(vm.deleteErrors.first().startsWith("알림을 지우지 못했어요."))
    }

    @Test fun `가짜 견적의 수수료는 상품 금액의 10%를 100원 단위로 올린다`() = runTest(dispatcher) {
        val p = FakeData.products.first()
        val q = FakeOrderRepository().quote(QuoteRequest(1, listOf(OrderItemRequest(p.id, 1)))).getOrThrow()
        assertEquals((q.itemsAmount + 999) / 1000 * 100, q.serviceFee)
        assertEquals(0, q.serviceFee % 100)
        assertTrue(q.serviceFee * 10 >= q.itemsAmount)
        assertEquals(q.itemsAmount + q.serviceFee + q.deliveryFee, q.totalAmount)
    }

    private fun ids(vm: NotificationViewModel) = (vm.state.value as UiState.Success).data.map { it.id }

    private class Members(private val result: Result<Unit>) : MemberRepository {
        val deleted = mutableListOf<Long>()
        override suspend fun getMe() = Result.failure<MemberDto>(UnsupportedOperationException())
        override suspend fun updateNickname(nickname: String) = Result.success(Unit)
        override suspend fun getNotifications() = Result.success((1L..3L).map { NotificationDto(it, "ORDER_STATUS_CHANGED", "알림 $it", "내용", 1024, false, "2026-12-21T10:0$it:00") })
        override suspend fun deleteNotification(id: Long): Result<Unit> { deleted += id; return result }
        override suspend fun registerFcmToken(token: String) = Result.success(Unit)
    }
}
