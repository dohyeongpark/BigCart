package com.bigcart.customer

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.OrderStatusHistoryDto
import com.bigcart.customer.ui.order.completedAt
import com.bigcart.customer.ui.order.koreanClock
import com.bigcart.customer.ui.order.koreanDayClock
import com.bigcart.customer.ui.order.previewDeliveredOrder
import com.bigcart.customer.ui.order.receivedItems
import com.bigcart.customer.ui.order.reviewRoute
import com.bigcart.customer.ui.review.ReviewEditUiState
import com.bigcart.customer.ui.review.ratingLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** 배달 완료 화면·상품평 쓰기 화면의 표시 규칙(SCRUM-22). */
class DeliveryCompletedTest {
    private val order = previewDeliveredOrder

    @Test fun `received items are only picked ones`() {
        val names = receivedItems(order).map { it.name }
        assertEquals(listOf("무항생제 특란 30구", "그릭요거트 1kg", "우유 2.3L×2"), names)
        assertTrue(receivedItems(order).none { it.status == ItemStatus.SOLD_OUT })
    }

    @Test fun `completed time comes from server history`() {
        assertEquals(LocalDateTime.of(2026, 12, 19, 18, 0), completedAt(order.history))
        assertNull(completedAt(emptyList()))
        assertNull(completedAt(listOf(OrderStatusHistoryDto(OrderStatus.COMPLETED, "잘못된 값"))))
        // 서버가 초 단위 소수·오프셋을 붙여도 읽는다.
        assertEquals(LocalDateTime.of(2026, 12, 19, 9, 5), completedAt(listOf(OrderStatusHistoryDto(OrderStatus.COMPLETED, "2026-12-19T09:05:00.123+09:00"))))
    }

    @Test fun `korean clock text`() {
        assertEquals("오후 6:00", LocalDateTime.of(2026, 12, 19, 18, 0).koreanClock())
        assertEquals("오전 12:05", LocalDateTime.of(2026, 12, 19, 0, 5).koreanClock())
        assertEquals("오후 12:30", LocalDateTime.of(2026, 12, 19, 12, 30).koreanClock())
        assertEquals("토요일 오후 6:00", LocalDateTime.of(2026, 12, 19, 18, 0).koreanDayClock())
    }

    @Test fun `review route carries order number and photo for the card`() {
        val egg = order.items[1].copy(imageUrl = "https://img/egg.jpg")
        val route = reviewRoute(order.status, egg, order.id)!!
        assertEquals(1024L, route.orderId)
        assertEquals("https://img/egg.jpg", route.imageUrl)
        assertEquals(12L, route.orderItemId)
        assertNull(reviewRoute(order.status, order.items[0], order.id)) // 품절은 상품평 없음
        assertEquals(7L, reviewRoute(order.status, order.items[2], order.id)?.reviewId) // 이미 쓴 글은 수정
    }

    @Test fun `rating label and save button`() {
        assertEquals("별점을 선택해 주세요.", ratingLabel(0))
        assertEquals("5점 · 아주 좋아요", ratingLabel(5))
        assertFalse(ReviewEditUiState().canSave)
        assertFalse(ReviewEditUiState(rating = 5, content = "  ").canSave)
        assertFalse(ReviewEditUiState(rating = 5, content = "좋아요", saving = true).canSave)
        assertTrue(ReviewEditUiState(rating = 5, content = "좋아요").canSave)
    }
}
