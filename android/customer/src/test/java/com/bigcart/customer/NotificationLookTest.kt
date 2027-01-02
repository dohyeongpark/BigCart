package com.bigcart.customer

import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.customer.ui.notification.notificationLook
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationLookTest {
    private fun note(type: String, title: String, roomId: Long? = null) =
        NotificationDto(1, type, title, "본문", 1, false, "2026-12-12T17:12:00", roomId)

    @Test fun `품절 알림은 상자 아이콘이다`() {
        assertEquals(BcIcons.box, notificationLook(note("ITEM_STATUS_CHANGED", "품절 안내")).icon)
        assertEquals(BcIcons.box, notificationLook(note("ITEM_SOLD_OUT", "품절 안내")).icon)
    }

    @Test fun `장보기 시작은 카트 아이콘이다`() {
        assertEquals(BcIcons.cart, notificationLook(note("ORDER_STATUS_CHANGED", "장보기를 시작했어요")).icon)
        assertEquals(BcIcons.cart, notificationLook(note("STORE_ARRIVED", "쇼퍼가 매장에 도착했어요")).icon)
    }

    @Test fun `배송 시작은 트럭 아이콘이다`() {
        assertEquals(BcIcons.truck, notificationLook(note("STATUS_CHANGED", "배송을 시작했어요")).icon)
    }

    @Test fun `주문 접수는 영수증 아이콘이다`() {
        assertEquals(BcIcons.receipt, notificationLook(note("STATUS_CHANGED", "주문이 접수됐어요")).icon)
    }

    @Test fun `소분 방 알림은 여러 사람 아이콘이다`() {
        assertEquals(BcIcons.groups, notificationLook(note("STATUS_CHANGED", "소분 방이 다 찼어요", roomId = 3)).icon)
    }
}
