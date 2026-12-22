package com.bigcart.customer

import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.OrderItemRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.customer.data.fake.FakeData
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.fake.FakeOrderRepository
import com.bigcart.customer.data.fake.fakeServiceFee
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** 대행 수수료(10% → 십의 자리에서 올림, 100원 단위)가 일반 주문과 소분 구매에서 같은지. */
class FakeQuoteFeeTest {
    @Test fun `수수료는 상품 금액의 10%를 십의 자리에서 올린다`() {
        assertEquals(1_300, fakeServiceFee(12_340)) // 1,234원
        assertEquals(1_200, fakeServiceFee(12_000)) // 딱 떨어지면 그대로
        assertEquals(1_300, fakeServiceFee(12_001)) // 1,200.1원
        assertEquals(1_300, fakeServiceFee(12_010)) // 1,201원
        assertEquals(100, fakeServiceFee(1))
        assertEquals(0, fakeServiceFee(0))
    }

    @Test fun `일반 주문은 견적과 주문 상세의 수수료·합계가 같다`() = runTest {
        val repo = FakeOrderRepository()
        val items = listOf(OrderItemRequest(FakeData.products.first().id, 1))
        val q = repo.quote(QuoteRequest(1, items)).getOrThrow()
        assertEquals(fakeServiceFee(q.itemsAmount), q.serviceFee)
        assertEquals(q.itemsAmount + q.serviceFee + q.deliveryFee, q.totalAmount)

        val id = repo.createOrder(CreateOrderRequest(1, items, address = "대구 북구 예시로 24")).getOrThrow()
        val order = repo.getOrder(id).getOrThrow()
        assertEquals(q.serviceFee, order.serviceFee)
        assertEquals(q.deliveryFee, order.deliveryFee)
        assertEquals(q.totalAmount, order.totalAmount)
    }

    @Test fun `소분 구매도 같은 수수료를 더한다`() {
        // 매운라면 2,100원 × 3개 = 6,300원 → 수수료 630원 → 700원, 배달비 3,500원
        val q = FakeGroupBuyData.quote(FakeGroupBuyData.ramenRoom, mapOf(FakeGroupBuyData.ramen.id to 3))
        assertEquals(6_300, q.itemsAmount)
        assertEquals(700, q.serviceFee)
        assertEquals(10_500, q.total)
    }
}
