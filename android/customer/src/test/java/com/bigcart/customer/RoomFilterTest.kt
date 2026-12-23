package com.bigcart.customer

import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.ui.groupbuy.RoomBadge
import com.bigcart.customer.ui.groupbuy.RoomFilter
import com.bigcart.customer.ui.groupbuy.badge
import com.bigcart.customer.ui.groupbuy.filteredBy
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

/** 소분 구매 방 목록의 걸러 보기와 카드의 모집 상태. */
class RoomFilterTest {
    private val now = LocalDateTime.of(2099, 12, 20, 12, 0)
    private val open = FakeGroupBuyData.yogurtRoom
    private val host = FakeGroupBuyData.ramenRoom.copy(id = 11, isHost = true)
    private val joinedFull = FakeGroupBuyData.run { ramenRoom.withMine(9001, 8) }.copy(id = 12, status = SplitRoomStatus.FULL)
    private val closed = open.copy(id = 13, closesAt = now.minusMinutes(1))
    private val canceled = open.copy(id = 14, status = SplitRoomStatus.CANCELED)
    private val rooms = listOf(open, host, joinedFull, closed, canceled)

    private fun ids(filter: RoomFilter) = rooms.filteredBy(filter, now).map { it.id }

    @Test fun `전체는 서버가 준 순서 그대로다`() = assertEquals(rooms.map { it.id }, ids(RoomFilter.All))

    @Test fun `내가 속한 방은 방장이거나 참여한 방이다`() = assertEquals(listOf(11L, 12L), ids(RoomFilter.Mine))

    @Test fun `모집 중인 방에는 다 찬 방과 마감·취소된 방이 없다`() = assertEquals(listOf(open.id, 11L), ids(RoomFilter.Recruiting))

    @Test fun `카드의 모집 상태`() {
        assertEquals(RoomBadge.Recruiting, open.badge(now))
        assertEquals(RoomBadge.Full, joinedFull.badge(now))
        assertEquals(RoomBadge.Closed, closed.badge(now))
        assertEquals(RoomBadge.Canceled, canceled.badge(now))
    }
}
