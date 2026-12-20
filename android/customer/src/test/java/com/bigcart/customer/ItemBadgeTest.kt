package com.bigcart.customer

import com.bigcart.core.designsystem.BadgeState
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.customer.ui.common.badge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 주문 상세 품목 배지. 서버 품목·주문 상태를 표시만 한다. */
class ItemBadgeTest {

    @Test fun `pending item waits before shopping and is searched while shopping`() {
        assertEquals(BadgeState.Waiting, ItemStatus.PENDING.badge(OrderStatus.PLACED))
        assertEquals(BadgeState.Waiting, ItemStatus.PENDING.badge(OrderStatus.ASSIGNED))
        assertEquals(BadgeState.Searching, ItemStatus.PENDING.badge(OrderStatus.SHOPPING))
    }

    @Test fun `pending item of a canceled order has no badge`() {
        assertNull(ItemStatus.PENDING.badge(OrderStatus.CANCELED))
    }

    @Test fun `picked and sold out keep their badge even after cancel`() {
        assertEquals(BadgeState.Packed, ItemStatus.PICKED.badge(OrderStatus.CANCELED))
        assertEquals(BadgeState.OutOfStock, ItemStatus.SOLD_OUT.badge(OrderStatus.CANCELED))
    }
}
