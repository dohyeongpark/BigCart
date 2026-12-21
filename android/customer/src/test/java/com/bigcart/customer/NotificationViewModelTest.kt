package com.bigcart.customer

import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.ui.notification.NotificationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 알림함을 열면 서버에 모두 읽음을 알려 홈 종 아이콘의 빨간 점이 꺼지게 한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val rows = listOf(note(1, read = false), note(2, read = true))

    @Test fun `알림함을 열면 서버가 준 그대로 보여 주고 서버의 알림은 모두 읽음이 된다`() = runTest(dispatcher) {
        val server = FakeServer(rows)
        val vm = NotificationViewModel(server)
        advanceUntilIdle()

        assertEquals(UiState.Success(rows), vm.state.value)
        assertTrue(server.getNotifications().getOrThrow().all { it.read })
    }

    @Test fun `목록을 못 불러오면 읽음 처리를 하지 않는다`() = runTest(dispatcher) {
        val server = FakeServer(rows, listFails = true)
        val vm = NotificationViewModel(server)
        advanceUntilIdle()

        assertTrue(vm.state.value is UiState.Error)
        assertEquals(0, server.readAllCalls)
        assertEquals(rows, server.rows)
    }

    @Test fun `읽음 처리에 실패해도 목록은 보인다`() = runTest(dispatcher) {
        val server = FakeServer(rows, readAllFails = true)
        val vm = NotificationViewModel(server)
        advanceUntilIdle()

        assertEquals(UiState.Success(rows), vm.state.value)
    }

    @Test fun `알림을 지우면 그 카드만 사라지고 서버에서도 지워진다`() = runTest(dispatcher) {
        val server = FakeServer(rows)
        val vm = NotificationViewModel(server)
        advanceUntilIdle()

        vm.delete(1)
        advanceUntilIdle()

        assertEquals(UiState.Success(listOf(rows[1])), vm.state.value)
        assertTrue(server.rows.none { it.id == 1L })
    }

    @Test fun `이미 지워진 알림이면 서버가 NOT_FOUND 를 줘도 카드를 지우고 안내는 띄우지 않는다`() = runTest(dispatcher) {
        val server = FakeServer(rows)
        val vm = NotificationViewModel(server)
        val messages = collectMessages(vm)
        advanceUntilIdle()
        server.deleteNotification(1) // 다른 기기에서 먼저 지웠다

        vm.delete(1)
        advanceUntilIdle()

        assertEquals(UiState.Success(listOf(rows[1])), vm.state.value)
        assertEquals(emptyList<String>(), messages)
    }

    @Test fun `네트워크 오류로 못 지우면 목록은 그대로 두고 안내를 한 번 띄운다`() = runTest(dispatcher) {
        val server = FakeServer(rows, deleteFails = true)
        val vm = NotificationViewModel(server)
        val messages = collectMessages(vm)
        advanceUntilIdle()

        vm.delete(1)
        advanceUntilIdle()

        assertEquals(UiState.Success(rows), vm.state.value)
        assertEquals(listOf(ApiErrorCode.NETWORK.message), messages)
    }

    /** SharedFlow 는 구독자가 없으면 값을 버리므로 delete 전에 먼저 모은다. */
    private fun TestScope.collectMessages(vm: NotificationViewModel): List<String> {
        val messages = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messages.toList(messages) }
        return messages
    }

    private fun note(id: Long, read: Boolean) = NotificationDto(id, "ORDER_STATUS", "주문 접수", "본문", 4, read, "2026-12-17T10:00:00")

    /**
     * 서버처럼 동작한다: 모두 읽음을 받으면 이후 목록 조회에 바뀐 read 값을 돌려준다.
     * 없는 알림을 지우면 NOT_FOUND.
     */
    private class FakeServer(
        rows: List<NotificationDto>,
        private val listFails: Boolean = false,
        private val readAllFails: Boolean = false,
        private val deleteFails: Boolean = false,
    ) : MemberRepository {
        var rows = rows
            private set
        var readAllCalls = 0
            private set

        override suspend fun getMe(): Result<MemberDto> = Result.failure(UnsupportedOperationException())
        override suspend fun updateNickname(nickname: String): Result<Unit> = Result.success(Unit)
        override suspend fun getNotifications(): Result<List<NotificationDto>> =
            if (listFails) Result.failure(IllegalStateException("network")) else Result.success(rows)
        override suspend fun markAllNotificationsRead(): Result<Unit> {
            readAllCalls++
            if (readAllFails) return Result.failure(IllegalStateException("network"))
            rows = rows.map { it.copy(read = true) }
            return Result.success(Unit)
        }
        override suspend fun deleteNotification(notificationId: Long): Result<Unit> {
            if (deleteFails) return Result.failure(ApiException(ApiErrorCode.NETWORK))
            if (rows.none { it.id == notificationId }) return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
            rows = rows.filterNot { it.id == notificationId }
            return Result.success(Unit)
        }
        override suspend fun registerFcmToken(token: String): Result<Unit> = Result.success(Unit)
    }
}
