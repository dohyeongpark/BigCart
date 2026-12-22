package com.bigcart.core.fcm

import com.bigcart.core.datastore.Session
import com.bigcart.core.network.dto.Role
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class FcmEventTest {
    private fun sessionOf(memberId: Long): Session {
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"sub":"$memberId"}""".toByteArray())
        return Session("header.$payload.signature", Role.CUSTOMER, approved = true)
    }

    private fun pushTo(userId: Long?) =
        FcmEvent(FcmType.ORDER_STATUS_CHANGED, orderId = 7, title = "배송을 시작했어요", body = null, userId = userId)

    @Test fun `로그인한 회원 앞으로 온 푸시는 받는다`() {
        assertTrue(pushTo(userId = 2).isFor(sessionOf(2)))
    }

    @Test fun `같은 폰의 앞 계정 앞으로 온 푸시는 받지 않는다`() {
        assertFalse(pushTo(userId = 2).isFor(sessionOf(3)))
    }

    @Test fun `받는 회원을 보내지 않는 예전 서버의 푸시는 받는다`() {
        assertTrue(pushTo(userId = null).isFor(sessionOf(2)))
    }

    /** 가짜 저장소로 로그인하면 토큰에 회원 번호가 없다. 진짜 계정 앞으로 온 푸시를 보여 주면 안 된다. */
    @Test fun `누구인지 모르는 로그인이면 회원이 적힌 푸시를 받지 않는다`() {
        assertFalse(pushTo(userId = 2).isFor(Session("fake-token", Role.CUSTOMER, approved = true)))
    }

    @Test fun splitRoomMessageCarriesRoomId() {
        val e = fcmEventOf(mapOf("type" to "ORDER_STATUS_CHANGED", "orderId" to "51", "roomId" to "7", "title" to "소분 구매가 접수됐어요", "body" to "b"))
        assertEquals(FcmEvent(FcmType.ORDER_STATUS_CHANGED, 51, "소분 구매가 접수됐어요", "b", roomId = 7), e)
    }

    @Test fun normalOrderHasNoRoomId() {
        val e = fcmEventOf(mapOf("type" to "ITEM_STATUS_CHANGED", "orderId" to "51"), fallbackTitle = "t")
        assertEquals(FcmType.ITEM_STATUS_CHANGED, e.type)
        assertEquals("t", e.title)
        assertNull(e.roomId)
    }

    /** 남의 방 소식이 주문 이벤트로 새면 모든 폰이 주문내역과 알림함까지 다시 받는다. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun `소분 방이 바뀐 신호는 방 번호만 전하고 주문 이벤트로는 가지 않는다`() = runTest(UnconfinedTestDispatcher()) {
        val events = mutableListOf<FcmEvent>()
        val rooms = mutableListOf<Long>()
        backgroundScope.launch { FcmEventBus.events.collect { events += it } }
        backgroundScope.launch { FcmEventBus.splitRoomChanges.collect { rooms += it } }

        FcmEventBus.publish(fcmEventOf(mapOf("type" to "SPLIT_ROOM_CHANGED", "roomId" to "7", "userId" to "2")))
        assertEquals(listOf(7L), rooms)
        assertEquals(emptyList<FcmEvent>(), events)

        // 방 번호가 있는 주문 알림은 전처럼 주문 이벤트로만 간다.
        val order = fcmEventOf(mapOf("type" to "ORDER_STATUS_CHANGED", "orderId" to "51", "roomId" to "7"))
        FcmEventBus.publish(order)
        assertEquals(listOf(7L), rooms)
        assertEquals(listOf(order), events)
    }

    @Test fun `소분 방이 바뀐 신호는 제목 없이 바뀐 방과 받는 회원만 담는다`() {
        val e = fcmEventOf(mapOf("type" to "SPLIT_ROOM_CHANGED", "roomId" to "7", "userId" to "2"))
        assertEquals(FcmEvent(FcmType.SPLIT_ROOM_CHANGED, orderId = null, title = null, body = null, userId = 2, roomId = 7), e)
    }

    @Test fun unknownOrBrokenValues() {
        val e = fcmEventOf(mapOf("type" to "SOMETHING", "roomId" to "abc"))
        assertEquals(FcmType.UNKNOWN, e.type)
        assertNull(e.roomId)
        assertEquals(FcmType.UNKNOWN, fcmEventOf(emptyMap()).type)
    }
}
