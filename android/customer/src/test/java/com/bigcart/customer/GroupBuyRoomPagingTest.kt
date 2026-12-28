package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.api.OrderApi
import com.bigcart.core.network.api.SplitRoomApi
import com.bigcart.core.network.dto.SplitRoomDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.core.network.dto.SplitStoreDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.MoreRooms
import com.bigcart.customer.data.groupbuy.SPLIT_ROOM_PAGE_SIZE
import com.bigcart.customer.data.groupbuy.SplitRoomCursor
import com.bigcart.customer.data.remote.RemoteGroupBuyRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.groupbuy.GroupBuyViewModel
import com.bigcart.customer.ui.groupbuy.RoomFilter
import com.bigcart.customer.ui.groupbuy.hasMoreFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * 소분 방 목록: 서버가 내 방(방장이거나 참여한 방) 전부와 그 밖의 방 [SPLIT_ROOM_PAGE_SIZE] 건을 주고,
 * 목록 끝에서 다음 묶음을 이어 붙인다. 10초마다 다시 받아도 이어 받은 묶음은 남는다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupBuyRoomPagingTest {
    private val dispatcher = StandardTestDispatcher()
    private val page = SPLIT_ROOM_PAGE_SIZE

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private inline fun <reified T> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ -> error("부르지 않아야 함: ${m.name}") } as T

    private val member = MutableStateFlow<Long?>(1L)
    private fun TestScope.repo(server: Server) =
        RemoteGroupBuyRepository(server, unused<OrderApi>(), unused<ProductRepository>(), member, backgroundScope)

    private fun RemoteGroupBuyRepository.ids() = rooms.value!!.map { it.id }

    /** 내 방 둘(가장 오래된 방) + 모집 중인 방 60개(101~160) + 다 찬 방 70개(201~270). */
    private fun crowded(paged: Boolean = true) = Server(
        listOf(room(1, SplitRoomStatus.OPEN, isHost = true), room(2, SplitRoomStatus.FULL, myOrderId = 9)) +
            (101L..160L).map { room(it, SplitRoomStatus.OPEN) } + (201L..270L).map { room(it, SplitRoomStatus.FULL) },
        paged,
    )

    @Test fun `내 방은 첫 묶음에 모두 있고 그 밖의 방은 끝에서 이어 붙인다`() = runTest(dispatcher) {
        val server = crowded()
        val repo = repo(server)
        repo.refreshRooms().getOrThrow()
        // 내 방 둘은 최신순으로 한 묶음만 받으면 목록 밖이다
        assertEquals((160L downTo 111L) + 1L + 2L, repo.ids())
        assertEquals(MoreRooms.Recruiting, repo.moreRooms.value)

        repo.loadMoreRooms().getOrThrow()
        assertEquals(MoreRooms.FullOnly, repo.moreRooms.value)
        repo.loadMoreRooms().getOrThrow()
        assertEquals(MoreRooms.None, repo.moreRooms.value)
        assertEquals(server.all().map { it.id }, repo.ids())
        // 내 방을 뺀 마지막 방의 상태와 번호를 자리로 보낸다
        assertEquals(
            listOf(null, SplitRoomCursor(SplitRoomStatus.OPEN, 111), SplitRoomCursor(SplitRoomStatus.FULL, 231)),
            server.requests,
        )

        // 다 받은 뒤에는 요청하지 않는다
        repo.loadMoreRooms().getOrThrow()
        assertEquals(3, server.requests.size)
    }

    @Test fun `다시 받아도 이어 받은 묶음이 남고 새 값으로 바뀐다`() = runTest(dispatcher) {
        val server = crowded()
        val repo = repo(server)
        repo.refreshRooms().getOrThrow()
        repo.loadMoreRooms().getOrThrow()
        val loaded = repo.ids()
        assertEquals(2 + page * 2, loaded.size)

        // 둘째 묶음의 방 하나는 제목이 바뀌고 하나는 닫혔다
        server.rooms = server.rooms.filter { it.id != 105L }.map { if (it.id == 250L) it.copy(title = "바뀐 방") else it }
        server.requests.clear()
        repo.refreshRooms().getOrThrow()

        // 닫힌 방이 빠진 자리에는 다음 방이 올라온다(다 찬 방 230)
        assertEquals(server.all().map { it.id }.filter { it in loaded || it == 230L }, repo.ids())
        assertEquals("바뀐 방", repo.rooms.value!!.first { it.id == 250L }.title)
        assertFalse(105L in repo.ids())
        assertEquals(listOf(null, SplitRoomCursor(SplitRoomStatus.OPEN, 111)), server.requests)
        assertEquals(MoreRooms.FullOnly, repo.moreRooms.value)
    }

    @Test fun `방 하나만 따로 받아 둔 뒤쪽 방은 다시 받아도 남고 다 받은 뒤에는 서버에 없으면 빠진다`() = runTest(dispatcher) {
        val server = crowded()
        val repo = repo(server)
        repo.refreshRooms().getOrThrow()
        // 아직 받지 않은 뒤쪽 방을 열어 봤다
        repo.room(210).getOrThrow()
        assertTrue(210L in repo.ids())

        repo.refreshRooms().getOrThrow()
        // 다 찬 방끼리는 최신순이라 210 이 내 방 2 보다 앞이다
        assertEquals((160L downTo 111L) + 1L + 210L + 2L, repo.ids())

        // 그 방이 닫힌 뒤 끝까지 받으면 목록에서 빠진다
        server.rooms = server.rooms.filter { it.id != 210L }
        repo.loadMoreRooms().getOrThrow()
        repo.loadMoreRooms().getOrThrow()
        repo.refreshRooms().getOrThrow()
        assertEquals(MoreRooms.None, repo.moreRooms.value)
        assertEquals(server.all().map { it.id }, repo.ids())
    }

    @Test fun `받아 둔 방이 다 차서 아직 받지 않은 아래쪽으로 내려가도 목록에 남고 닫힌 방만 빠진다`() = runTest(dispatcher) {
        val server = crowded()
        val repo = repo(server)
        repo.refreshRooms().getOrThrow()
        // 다 찬 방은 모집 중인 방 60개 뒤라 첫 묶음 밖이다. 150 은 다 찼고 140 은 닫혔다.
        server.rooms = server.rooms.filter { it.id != 140L }.map { if (it.id == 150L) it.copy(status = SplitRoomStatus.FULL) else it }

        repo.refreshRooms().getOrThrow()
        assertEquals(((160L downTo 109L) - 150L - 140L) + 1L + 150L + 2L, repo.ids())
        assertEquals(SplitRoomStatus.FULL, repo.rooms.value!!.first { it.id == 150L }.status)
        assertEquals(listOf(150L, 140L), server.checked)

        // 다 찬 것을 안 방은 다시 확인하지 않는다
        repo.refreshRooms().getOrThrow()
        assertEquals(2, server.checked.size)
        assertTrue(150L in repo.ids())

        // 한꺼번에 여러 방이 빠지면(금요일 밤 마감) 몇 개만 확인한다
        server.rooms = server.rooms.filter { it.id !in 151L..160L }
        repo.refreshRooms().getOrThrow()
        assertEquals(listOf(150L, 140L, 160L, 159L, 158L), server.checked)
        assertFalse(repo.ids().any { it in 151L..160L })
    }

    @Test fun `읽는 사이 다 찬 방이 다시 와도 겹치지 않고 모집 중인 방을 건너뛰지 않는다`() = runTest(dispatcher) {
        val server = crowded()
        val repo = repo(server)
        repo.refreshRooms().getOrThrow()
        // 첫 묶음의 마지막 방(111)이 다 찼다. 자리는 받았을 때의 상태(OPEN)로 보낸다.
        server.rooms = server.rooms.map { if (it.id == 111L) it.copy(status = SplitRoomStatus.FULL) else it }

        repo.loadMoreRooms().getOrThrow()
        assertTrue(repo.ids().containsAll((101L..110L).toList()))
        repo.loadMoreRooms().getOrThrow()
        assertEquals(MoreRooms.None, repo.moreRooms.value)
        assertEquals(server.all().map { it.id }, repo.ids())
        assertEquals(SplitRoomStatus.FULL, repo.rooms.value!!.first { it.id == 111L }.status)
    }

    @Test fun `나눠 주지 않는 이전 서버가 전체를 다시 줘도 방이 겹치지 않고 끝난다`() = runTest(dispatcher) {
        val server = crowded(paged = false)
        val repo = repo(server)
        repo.refreshRooms().getOrThrow()
        assertEquals(server.all().map { it.id }, repo.ids())

        repo.loadMoreRooms().getOrThrow()
        assertEquals(MoreRooms.None, repo.moreRooms.value)
        assertEquals(server.all().map { it.id }, repo.ids())
        repo.refreshRooms().getOrThrow()
        assertEquals(server.all().map { it.id }, repo.ids())
    }

    @Test fun `다음 묶음을 못 받으면 목록과 자리는 그대로고 다시 받을 수 있다`() = runTest(dispatcher) {
        val server = crowded()
        val repo = repo(server)
        repo.refreshRooms().getOrThrow()
        server.fail = true
        assertTrue(repo.loadMoreRooms().isFailure)
        assertTrue(repo.refreshRooms().isFailure)
        assertEquals(2 + page, repo.ids().size)
        assertEquals(MoreRooms.Recruiting, repo.moreRooms.value)

        server.fail = false
        repo.loadMoreRooms().getOrThrow()
        assertEquals(2 + page * 2, repo.ids().size)
    }

    @Test fun `계정이 바뀌면 받아 둔 방과 이어 받을 자리를 비운다`() = runTest(dispatcher) {
        val server = crowded()
        val repo = repo(server)
        runCurrent()
        repo.refreshRooms().getOrThrow()
        member.value = 2L
        runCurrent()
        assertNull(repo.rooms.value)
        assertEquals(MoreRooms.None, repo.moreRooms.value)

        repo.loadMoreRooms().getOrThrow()
        assertEquals(1, server.requests.size)
    }

    @Test fun `걸러 보기마다 더 받을 방이 있는지가 다르다`() {
        // 내 방은 첫 묶음에 모두 온다
        assertFalse(MoreRooms.Recruiting.hasMoreFor(RoomFilter.Mine))
        assertTrue(MoreRooms.Recruiting.hasMoreFor(RoomFilter.Recruiting))
        assertTrue(MoreRooms.Recruiting.hasMoreFor(RoomFilter.All))
        // 다 찬 방만 남았으면 모집 중인 방은 더 없다
        assertFalse(MoreRooms.FullOnly.hasMoreFor(RoomFilter.Recruiting))
        assertTrue(MoreRooms.FullOnly.hasMoreFor(RoomFilter.All))
        assertFalse(RoomFilter.entries.any { MoreRooms.None.hasMoreFor(it) })
    }

    @Test fun `목록 끝에서 받는 동안 또 불러도 한 번만 요청하고 실패하면 다시 시도할 수 있다`() = runTest(dispatcher) {
        val repo = SlowMore()
        val vm = GroupBuyViewModel(repo, StoreSelection(), offlineCart())
        vm.loadMoreRooms(); vm.loadMoreRooms()
        runCurrent()
        assertTrue(vm.state.value.loadingMoreRooms)
        advanceUntilIdle()
        assertEquals(1, repo.calls)
        assertFalse(vm.state.value.loadingMoreRooms)
        assertFalse(vm.state.value.moreRoomsFailed)

        repo.fail = true
        vm.loadMoreRooms(); advanceUntilIdle()
        assertTrue(vm.state.value.moreRoomsFailed)

        repo.fail = false
        vm.loadMoreRooms(); advanceUntilIdle()
        assertFalse(vm.state.value.moreRoomsFailed)
        assertEquals(3, repo.calls)
    }

    private class SlowMore : GroupBuyRepository by FakeGroupBuyRepository({}) {
        var calls = 0
        var fail = false
        override suspend fun loadMoreRooms(): Result<Unit> {
            calls++
            delay(100)
            return if (fail) Result.failure(ApiException(ApiErrorCode.NETWORK)) else Result.success(Unit)
        }
    }

    /**
     * 서버 흉내. 목록 순서는 모집 중인 방이 위, 다 찬 방이 아래, 각각 최신순이다.
     * 첫 요청에는 내 방 전부와 그 밖의 방 한 묶음을, 자리를 받으면 그 뒤의 방(내 방 제외)만 준다.
     */
    private class Server(var rooms: List<SplitRoomDto>, private val paged: Boolean = true) : SplitRoomApi by proxy() {
        /** 요청마다 받은 자리(첫 묶음은 null). */
        val requests = mutableListOf<SplitRoomCursor?>()
        /** 하나씩 따로 받은 방 번호. */
        val checked = mutableListOf<Long>()
        var fail = false

        fun all() = rooms.sortedWith(compareBy<SplitRoomDto> { it.status == SplitRoomStatus.FULL }.thenByDescending { it.id })

        override suspend fun getRooms(size: Int?, afterStatus: SplitRoomStatus?, afterId: Long?): List<SplitRoomDto> {
            requests += if (afterStatus != null && afterId != null) SplitRoomCursor(afterStatus, afterId) else null
            if (fail) throw java.io.IOException("서버에 닿지 못함")
            if (!paged) return all()
            val (mine, others) = all().partition { it.isHost || it.myOrderId != null }
            val after = others.filter { r ->
                afterId == null || afterStatus == null ||
                    if ((r.status == SplitRoomStatus.FULL) == (afterStatus == SplitRoomStatus.FULL)) r.id < afterId else r.status == SplitRoomStatus.FULL
            }.take(size ?: SPLIT_ROOM_PAGE_SIZE)
            val ids = (if (afterId == null) mine + after else after).map { it.id }.toSet()
            return all().filter { it.id in ids }
        }

        /** 닫힌 방도 상태와 함께 준다. */
        override suspend fun getRoom(roomId: Long): SplitRoomDto {
            checked += roomId
            return rooms.firstOrNull { it.id == roomId } ?: room(roomId, SplitRoomStatus.CANCELED)
        }
    }

    private companion object {
        fun proxy(): SplitRoomApi =
            Proxy.newProxyInstance(SplitRoomApi::class.java.classLoader, arrayOf(SplitRoomApi::class.java)) { _, m, _ -> error("부르지 않아야 함: ${m.name}") } as SplitRoomApi

        fun room(id: Long, status: SplitRoomStatus, isHost: Boolean = false, myOrderId: Long? = null) = SplitRoomDto(
            id = id, title = "방 $id", status = status, store = SplitStoreDto(1, "코스트코 대구점"), products = emptyList(),
            memberCount = 1, deliveryFee = 3500, deliveryDate = "2026-12-26", closesAt = "2026-12-26T00:00:00",
            isHost = isHost, myOrderId = myOrderId,
        )
    }
}
