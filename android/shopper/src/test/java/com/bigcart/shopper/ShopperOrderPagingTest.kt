package com.bigcart.shopper

import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.fake.FakeShopperRepository
import com.bigcart.shopper.data.repository.SHOPPER_ORDER_PAGE_SIZE
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.ui.common.MoreOrders
import com.bigcart.shopper.ui.common.isFinished
import com.bigcart.shopper.ui.completed.CompletedDeliveriesViewModel
import com.bigcart.shopper.ui.home.ShopperHomeViewModel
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 쇼퍼 주문 목록: 서버가 [SHOPPER_ORDER_PAGE_SIZE] 건씩 나눠 주는 주문을 목록 끝에서 이어 붙인다.
 * 내 주문은 진행 중인 주문이 첫 응답에 모두 오고 끝난 주문만 나눠서 온다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShopperOrderPagingTest {
    private val dispatcher = StandardTestDispatcher()
    private val page = SHOPPER_ORDER_PAGE_SIZE

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // ---- 내가 맡은 주문 ----

    @Test fun `오래전에 수락한 진행 중인 주문은 첫 응답에 모두 있고 끝난 주문만 이어 붙인다`() = runTest(dispatcher) {
        // 진행 중인 주문 셋(1~3)이 가장 오래됐다. 최근 주문부터 한 묶음만 받으면 화면에서 사라진다.
        val server = PagedServer(mine = orders(1L..3L, OrderStatus.DELIVERING) + orders(4L..(page * 2 + 8L), OrderStatus.COMPLETED))
        val vm = ShopperHomeViewModel(server)
        vm.load(); advanceUntilIdle()
        assertEquals(listOf(3L, 2L, 1L), vm.myIds().take(3))
        assertEquals(3 + page, vm.myIds().size)
        assertEquals(MoreOrders.HasMore, vm.data().myMore)

        vm.loadMoreMine(); advanceUntilIdle()
        assertEquals(MoreOrders.HasMore, vm.data().myMore)
        vm.loadMoreMine(); advanceUntilIdle()
        assertEquals(MoreOrders.End, vm.data().myMore)
        assertEquals(server.myAll.map { it.id }, vm.myIds())
        // 앞 묶음의 마지막 끝난 주문 번호를 기준으로 보낸다
        assertEquals(listOf(null, page + 9L, 9L), server.myRequests)
    }

    @Test fun `끝난 주문이 한 묶음보다 적으면 더 불러오지 않는다`() = runTest(dispatcher) {
        // 진행 중인 주문이 한 묶음보다 많아도 끝난 주문이 적으면 다 받은 것이다.
        val server = PagedServer(mine = orders(1L..(page + 5L), OrderStatus.SHOPPING) + orders(101L..103L, OrderStatus.COMPLETED))
        val vm = ShopperHomeViewModel(server)
        vm.load(); advanceUntilIdle()
        assertEquals(MoreOrders.End, vm.data().myMore)
        assertEquals(page + 8, vm.myIds().size)
        vm.loadMoreMine(); advanceUntilIdle()
        assertEquals(listOf<Long?>(null), server.myRequests)
    }

    @Test fun `불러오는 중에 또 불러 달라고 해도 한 번만 요청한다`() = runTest(dispatcher) {
        val server = PagedServer(mine = orders(1L..(page + 5L), OrderStatus.COMPLETED))
        val vm = ShopperHomeViewModel(server)
        vm.load(); advanceUntilIdle()
        vm.loadMoreMine(); vm.loadMoreMine()
        assertEquals(MoreOrders.Loading, vm.data().myMore)
        advanceUntilIdle()
        assertEquals(2, server.myRequests.size)
        assertEquals(server.myAll.map { it.id }, vm.myIds())
    }

    @Test fun `다시 읽어도 더 받아 둔 끝난 주문은 남고 방금 끝낸 주문과 새로 맡은 주문이 앞에 붙는다`() = runTest(dispatcher) {
        val server = PagedServer(mine = orders(1L..(page + 5L), OrderStatus.COMPLETED) + order(200, OrderStatus.DELIVERING))
        val vm = ShopperHomeViewModel(server)
        vm.load(); advanceUntilIdle()
        vm.loadMoreMine(); advanceUntilIdle()
        assertEquals(MoreOrders.End, vm.data().myMore)

        server.finish(200)
        server.mine += order(300, OrderStatus.ASSIGNED)
        vm.load(); advanceUntilIdle()
        assertEquals(server.myAll.map { it.id }, vm.myIds())
        assertEquals(OrderStatus.COMPLETED, vm.data().myOrders.first { it.id == 200L }.status)
        assertEquals(MoreOrders.End, vm.data().myMore)
    }

    @Test fun `진행 중이던 주문이 끝나 첫 묶음 밖에 있으면 첫 묶음부터 다시 이어 받는다`() = runTest(dispatcher) {
        // 1번은 가장 오래된 주문이라, 끝나면 끝난 주문 목록의 맨 뒤(셋째 묶음)에 들어간다.
        val server = PagedServer(mine = order(1, OrderStatus.DELIVERING) + orders(2L..(page * 2 + 6L), OrderStatus.COMPLETED))
        val vm = ShopperHomeViewModel(server)
        vm.load(); advanceUntilIdle()
        vm.loadMoreMine(); advanceUntilIdle()
        vm.loadMoreMine(); advanceUntilIdle()
        assertEquals(MoreOrders.End, vm.data().myMore)

        server.finish(1)
        vm.load(); advanceUntilIdle()
        // 배달 중이라고 받아 둔 1번을 그대로 남기지 않는다
        assertEquals(page, vm.myIds().size)
        assertEquals(MoreOrders.HasMore, vm.data().myMore)

        vm.loadMoreMine(); advanceUntilIdle()
        vm.loadMoreMine(); advanceUntilIdle()
        assertEquals(MoreOrders.End, vm.data().myMore)
        assertEquals(server.myAll.map { it.id }, vm.myIds())
        assertTrue(vm.data().myOrders.all { it.isFinished })
    }

    @Test fun `다음 묶음을 못 받으면 목록은 그대로 두고 다시 시도할 수 있다`() = runTest(dispatcher) {
        val server = PagedServer(mine = orders(1L..(page + 5L), OrderStatus.COMPLETED))
        val vm = ShopperHomeViewModel(server)
        vm.load(); advanceUntilIdle()
        server.failMore = true
        vm.loadMoreMine(); advanceUntilIdle()
        assertEquals(MoreOrders.Failed, vm.data().myMore)
        assertEquals(page, vm.myIds().size)

        server.failMore = false
        vm.loadMoreMine(); advanceUntilIdle()
        assertEquals(MoreOrders.End, vm.data().myMore)
        assertEquals(server.myAll.map { it.id }, vm.myIds())
    }

    @Test fun `나눠 주지 않는 이전 서버가 전체를 다시 줘도 주문이 겹치지 않는다`() = runTest(dispatcher) {
        val server = PagedServer(
            mine = order(1, OrderStatus.SHOPPING) + orders(2L..(page + 6L), OrderStatus.COMPLETED),
            available = orders(501L..(501L + page + 4), OrderStatus.PLACED),
            paged = false,
        )
        val vm = ShopperHomeViewModel(server)
        vm.load(); advanceUntilIdle()
        assertEquals(page + 6, vm.myIds().size)
        assertEquals(page + 5, vm.availableIds().size)

        vm.loadMoreMine(); vm.loadMoreAvailable(); advanceUntilIdle()
        assertEquals(MoreOrders.End, vm.data().myMore)
        assertEquals(MoreOrders.End, vm.data().availableMore)
        assertEquals(server.mine.map { it.id }.sortedDescending(), vm.myIds())
        assertEquals(server.available.map { it.id }, vm.availableIds())
    }

    // ---- 수락 대기 주문 ----

    @Test fun `수락 대기 주문은 오래된 주문부터 받고 끝에서 더 최근 주문을 이어 붙인다`() = runTest(dispatcher) {
        val server = PagedServer(available = orders(501L..(500L + page * 2 + 5), OrderStatus.PLACED))
        val vm = ShopperHomeViewModel(server)
        vm.load(); advanceUntilIdle()
        assertEquals(MoreOrders.HasMore, vm.data().availableMore)
        assertEquals(page, vm.availableIds().size)

        vm.loadMoreAvailable(); advanceUntilIdle()
        vm.loadMoreAvailable(); advanceUntilIdle()
        assertEquals(MoreOrders.End, vm.data().availableMore)
        assertEquals(server.available.map { it.id }, vm.availableIds())
        assertEquals(listOf(null, 500L + page, 500L + page * 2), server.availableRequests)
    }

    @Test fun `다시 읽으면 수락 대기 주문은 첫 묶음부터 다시 보여 줘서 남이 수락한 주문이 남지 않는다`() = runTest(dispatcher) {
        val server = PagedServer(available = orders(501L..(500L + page + 5), OrderStatus.PLACED))
        val vm = ShopperHomeViewModel(server)
        vm.load(); advanceUntilIdle()
        vm.loadMoreAvailable(); advanceUntilIdle()
        assertEquals(page + 5, vm.availableIds().size)

        // 둘째 묶음에 있던 주문을 다른 쇼퍼가 수락했다
        val taken = 500L + page + 2
        server.available = server.available.filter { it.id != taken }
        vm.load(); advanceUntilIdle()
        assertEquals(server.available.take(page).map { it.id }, vm.availableIds())
        assertEquals(MoreOrders.HasMore, vm.data().availableMore)

        vm.loadMoreAvailable(); advanceUntilIdle()
        assertEquals(server.available.map { it.id }, vm.availableIds())
        assertEquals(MoreOrders.End, vm.data().availableMore)
    }

    @Test fun `이어 받는 동안 목록이 첫 묶음으로 바뀌면 그 묶음은 버리고 새 목록 끝에서 다시 받는다`() = runTest(dispatcher) {
        val server = PagedServer(available = orders(501L..(500L + page * 2 + 5), OrderStatus.PLACED))
        val vm = ShopperHomeViewModel(server)
        vm.load(); advanceUntilIdle()
        vm.loadMoreAvailable(); advanceUntilIdle()
        assertEquals(page * 2, vm.availableIds().size)

        // 셋째 묶음을 받는 사이에 알림으로 목록을 다시 읽는다. 셋째 묶음을 그대로 붙이면 둘째 묶음이 빈다.
        server.moreDelay = 1_000
        vm.loadMoreAvailable()
        vm.load(); advanceUntilIdle()
        assertEquals(server.available.take(page).map { it.id }, vm.availableIds())
        assertEquals(MoreOrders.HasMore, vm.data().availableMore)

        vm.loadMoreAvailable(); advanceUntilIdle()
        assertEquals(server.available.take(page * 2).map { it.id }, vm.availableIds())
    }

    // ---- 완료한 배달 화면 ----

    @Test fun `완료한 배달은 끝에서 이어 붙이고 취소한 주문만 온 묶음 뒤에도 계속 받는다`() = runTest(dispatcher) {
        // 최근 주문부터: 완료 한 묶음, 취소 한 묶음, 완료 10건. 진행 중인 주문은 완료한 배달에 넣지 않는다.
        val server = PagedServer(
            mine = orders(1L..10L, OrderStatus.COMPLETED) + orders(11L..(10L + page), OrderStatus.CANCELED) +
                orders((11L + page)..(10L + page * 2), OrderStatus.COMPLETED) + order(900, OrderStatus.DELIVERING),
        )
        val vm = CompletedDeliveriesViewModel(server)
        advanceUntilIdle()
        assertEquals(page, vm.completedIds().size)
        assertEquals(MoreOrders.HasMore, vm.more.value)

        vm.loadMore(); advanceUntilIdle()
        assertEquals(page, vm.completedIds().size)
        assertEquals(MoreOrders.HasMore, vm.more.value)

        vm.loadMore(); advanceUntilIdle()
        assertEquals(MoreOrders.End, vm.more.value)
        assertEquals(server.myAll.filter { it.status == OrderStatus.COMPLETED }.map { it.id }, vm.completedIds())
    }

    private fun ShopperHomeViewModel.data() = (state.value as UiState.Success).data
    private fun ShopperHomeViewModel.myIds() = data().myOrders.map { it.id }
    private fun ShopperHomeViewModel.availableIds() = data().available.map { it.id }
    private fun CompletedDeliveriesViewModel.completedIds() = (state.value as UiState.Success).data.map { it.id }

    /**
     * 서버 흉내. 주문 번호가 클수록 나중에 들어온 주문이다.
     * 내 주문은 진행 중인 주문 전부 + 끝난 주문을 최근 것부터 한 묶음, 수락 대기 주문은 오래된 것부터 한 묶음씩 준다.
     */
    private class PagedServer(
        var mine: List<ShopperOrderSummaryDto> = emptyList(),
        /** 오래된 주문부터. */
        var available: List<ShopperOrderSummaryDto> = emptyList(),
        private val paged: Boolean = true,
        private val delegate: FakeShopperRepository = FakeShopperRepository(),
    ) : ShopperRepository by delegate {
        /** 요청마다 받은 기준 주문 번호(첫 묶음은 null). */
        val myRequests = mutableListOf<Long?>()
        val availableRequests = mutableListOf<Long?>()
        var failMore = false
        /** 이어 받는 요청이 걸리는 시간(ms). */
        var moreDelay = 0L

        private val active get() = mine.filterNot { it.isFinished }.sortedByDescending { it.id }
        private val finished get() = mine.filter { it.isFinished }.sortedByDescending { it.id }
        /** 서버가 주는 순서로 본 내 주문 전부. */
        val myAll get() = active + finished

        fun finish(id: Long) { mine = mine.map { if (it.id == id) it.copy(status = OrderStatus.COMPLETED) else it } }

        override suspend fun getMyOrders(): Result<List<ShopperOrderSummaryDto>> {
            myRequests += null
            return Result.success(if (paged) active + finished.take(SHOPPER_ORDER_PAGE_SIZE) else mine.sortedByDescending { it.id })
        }

        override suspend fun getMyOrdersBefore(beforeId: Long): Result<List<ShopperOrderSummaryDto>> {
            myRequests += beforeId
            delay(moreDelay)
            if (failMore) return Result.failure(ApiException(ApiErrorCode.NETWORK))
            if (!paged) return Result.success(mine.sortedByDescending { it.id })
            // 끝난 주문 번호가 아니면 빈 목록
            return Result.success(finished.dropWhile { it.id != beforeId }.drop(1).take(SHOPPER_ORDER_PAGE_SIZE))
        }

        override suspend fun getAvailableOrders(): Result<List<ShopperOrderSummaryDto>> {
            availableRequests += null
            return Result.success(if (paged) available.take(SHOPPER_ORDER_PAGE_SIZE) else available)
        }

        override suspend fun getAvailableOrdersAfter(afterId: Long): Result<List<ShopperOrderSummaryDto>> {
            availableRequests += afterId
            delay(moreDelay)
            if (failMore) return Result.failure(ApiException(ApiErrorCode.NETWORK))
            return Result.success(if (paged) available.dropWhile { it.id != afterId }.drop(1).take(SHOPPER_ORDER_PAGE_SIZE) else available)
        }
    }

    private companion object {
        fun order(id: Long, status: OrderStatus) = listOf(
            ShopperOrderSummaryDto(
                id = id, storeName = "코스트코 대구점", status = status, customerName = "김○○", itemCount = 1,
                createdAt = "2026-12-01T%02d:%02d:%02d".format(id / 3600, id / 60 % 60, id % 60),
            ),
        )

        fun orders(ids: LongRange, status: OrderStatus) = ids.flatMap { order(it, status) }
    }
}
