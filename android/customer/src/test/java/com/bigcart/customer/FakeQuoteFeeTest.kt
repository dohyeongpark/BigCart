package com.bigcart.customer

import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.customer.data.fake.FakeData
import com.bigcart.customer.data.fake.FakeOrderRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SCRUM-102 가짜 견적의 수수료 100원 단위 올림. (알림 삭제 테스트는 master 의 NotificationViewModelTest 로 옮겨 갔다.) */
class FakeQuoteFeeTest {
    @Test fun `가짜 견적의 수수료는 상품 금액의 10%를 100원 단위로 올린다`() = runTest {
        val p = FakeData.products.first()
        val q = FakeOrderRepository().quote(QuoteRequest(1, listOf(OrderItemRequest(p.id, 1)))).getOrThrow()
        assertEquals((q.itemsAmount + 999) / 1000 * 100, q.serviceFee)
        assertEquals(0, q.serviceFee % 100)
        assertTrue(q.serviceFee * 10 >= q.itemsAmount)
        assertEquals(q.itemsAmount + q.serviceFee + q.deliveryFee, q.totalAmount)
    }
}
