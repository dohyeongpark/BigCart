package com.bigcart.shopper

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.api.ShopperApi
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderItemDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.core.network.dto.ShopperSplitRoomDto
import com.bigcart.core.network.dto.ShopperSplitRoomItemDto
import com.bigcart.core.network.dto.ShopperSplitRoomOrderDto
import com.bigcart.core.network.dto.ShopperSplitRoomProductDto
import com.bigcart.shopper.data.remote.RemoteShopperRepository
import com.bigcart.shopper.data.remote.RemoteSplitDeliveryRepository
import com.bigcart.shopper.data.repository.SplitDeliveryItem
import com.bigcart.shopper.ui.receipt.receiptInputs
import kotlinx.coroutines.test.runTest
import okhttp3.MultipartBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy

private const val RAMEN = "농심 신라면 120g x 30개"
private const val TUNA = "동원EPA 참치150g x 10"

/** 소분 구매 방: 서버는 참여자마다 주문을 주지만, 앱은 방 하나를 묶음을 사는 주문 한 건으로 보여 준다. */
class RemoteSplitRoomTest {
    private inline fun <reified T> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ -> error("부르지 않아야 함: ${m.name}") } as T

    /** 방 7 = 주문 51(라면 3개, 먼 곳) + 52(라면 27개·참치 10개, 가까운 곳). 동작은 방 전체에, 배달 완료만 주문 하나에 적용한다. */
    private class Server(real: ShopperApi) : ShopperApi by real {
        val status = linkedMapOf(51L to OrderStatus.PAID, 52L to OrderStatus.PAID)
        val called = mutableListOf<String>()

        private val room get() = ShopperSplitRoomDto(
            7, "라면 나눠요", status.values.minBy { it.ordinal },
            listOf(ShopperSplitRoomProductDto(124, RAMEN, 24_990, 30), ShopperSplitRoomProductDto(134, TUNA, 23_990, 10)),
            listOf(
                ShopperSplitRoomOrderDto(52, "나○○", listOf(ShopperSplitRoomItemDto(124, RAMEN, 27), ShopperSplitRoomItemDto(134, TUNA, 10)), "대구 북구 가상로 2", 900, status.getValue(52)),
                ShopperSplitRoomOrderDto(51, "김○○", listOf(ShopperSplitRoomItemDto(124, RAMEN, 3)), "대구 북구 가상로 1", 2_400, status.getValue(51)),
            ),
        )
        private fun detail(id: Long) = ShopperOrderDetailDto(
            id, "코스트코 대구점", status.getValue(id), "김○○", customerPhone = "010-0000-0000", address = "대구 북구 가상로 1",
            items = listOf(
                ShopperOrderItemDto(910, 124, RAMEN, 1, 24_990, "가공식품 구역", ItemStatus.PICKED),
                ShopperOrderItemDto(911, 134, TUNA, 1, 23_990, "가공식품 구역", ItemStatus.PICKED),
            ),
            itemsAmount = 48_980, paidAmount = 48_980, createdAt = "2026-12-22T15:00:00", splitRoom = room,
        )
        override suspend fun getMyOrders() = listOf(
            ShopperOrderSummaryDto(60, "코스트코 대구점", OrderStatus.PAID, "이○○", 4, "2026-12-22T16:00:00"),
        ) + status.map { (id, s) -> ShopperOrderSummaryDto(id, "코스트코 대구점", s, "김○○", 1, "2026-12-22T15:00:00", splitRoom = room) }
        override suspend fun getOrder(orderId: Long) = detail(orderId)
        override suspend fun depart(orderId: Long): ShopperOrderDetailDto {
            called += "depart $orderId"
            status.keys.forEach { status[it] = OrderStatus.DELIVERING }
            return detail(orderId)
        }
        override suspend fun doorDelivered(orderId: Long, photo: MultipartBody.Part): ShopperOrderDetailDto {
            called += "door $orderId"
            status[orderId] = OrderStatus.COMPLETED
            return detail(orderId)
        }
    }

    private val server = Server(unused())
    private val shopper = RemoteShopperRepository(server, unused<MemberApi>())
    private val split = RemoteSplitDeliveryRepository(shopper)

    @Test fun `같은 방의 주문은 한 줄로 합치고 일반 주문은 그대로 둔다`() = runTest {
        assertEquals(listOf(60L, 51L), shopper.getMyOrders().getOrThrow().map { it.id })
    }

    @Test fun `주문 상세는 상품마다 묶음 하나를 사는 수량과 금액으로 보인다`() = runTest {
        val o = shopper.getOrder(51).getOrThrow()
        assertEquals(listOf(1 to 24_990, 1 to 23_990), o.receiptInputs().map { it.quantity to it.orderAmount })
        assertEquals(48_980, o.paidAmount)
        assertNull(o.customerPhone)
    }

    @Test fun `출발은 한 번, 배달 완료는 배송지마다 부르고 다 마치면 완료가 된다`() = runTest {
        val ready = split.getDeliveries().getOrThrow().single()
        assertEquals(OrderStatus.PAID, ready.status)
        assertEquals(listOf(52L, 51L), ready.stops.map { it.orderId })
        assertEquals(listOf(RAMEN, TUNA), ready.products)
        assertEquals(listOf(SplitDeliveryItem(RAMEN, 27), SplitDeliveryItem(TUNA, 10)), ready.stops[0].items)
        assertNull(ready.currentStop)

        assertEquals(52L, split.depart(7).getOrThrow().currentStop?.orderId)
        val first = split.doorDelivered(7, 52, ByteArray(1)).getOrThrow()
        assertEquals(OrderStatus.DELIVERING, first.status)
        assertEquals(51L, first.currentStop?.orderId)
        // 열어 둔 주문이 먼저 끝나도 방이 남아 있으면 배달 목록과 주문 상태는 배송 중이다.
        assertEquals(OrderStatus.DELIVERING, shopper.getOrder(52).getOrThrow().status)
        assertEquals(1, split.getDeliveries().getOrThrow().size)

        assertEquals(OrderStatus.COMPLETED, split.doorDelivered(7, 51, ByteArray(1)).getOrThrow().status)
        assertEquals(emptyList<Any>(), split.getDeliveries().getOrThrow())
        assertEquals(listOf("depart 51", "door 52", "door 51"), server.called)
    }

    @Test fun `내 방이 아니면 출발하지 않는다`() = runTest {
        assertEquals(ApiErrorCode.NOT_FOUND, (split.depart(8).exceptionOrNull() as ApiException).code)
        assertEquals(emptyList<String>(), server.called)
    }
}
