package com.bigcart.customer

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.network.api.OrderApi
import com.bigcart.core.network.api.SplitRoomApi
import com.bigcart.core.network.dto.ChangeSplitItemsRequest
import com.bigcart.core.network.dto.CreateOrderResponse
import com.bigcart.core.network.dto.CreateSplitRoomRequest
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.SplitItemRequest
import com.bigcart.core.network.dto.SplitQuoteRequest
import com.bigcart.core.network.dto.SplitQuoteResponse
import com.bigcart.core.network.dto.SplitRoomDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.remote.RemoteGroupBuyRepository
import com.bigcart.customer.data.repository.ProductRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy

/** 상품이 여러 개인 방을 서버에 보내고 응답을 화면 모델로 옮기는지. */
class RemoteGroupBuyRepositoryTest {
    private inline fun <reified T> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ -> error("부르지 않아야 함: ${m.name}") } as T

    private val json = NetworkModule.provideJson()
    private val sent = mutableListOf<Any>()
    private var tuna = 0

    /** 라면 24/30, 참치 4/10. [tuna] 는 내가 고른 참치 수. */
    private val room get() = json.decodeFromString<SplitRoomDto>(
        """{"id":1,"title":"라면과 참치","status":"OPEN","store":{"id":1,"name":"코스트코 대구점"},
        "products":[{"product":{"id":124,"name":"농심 신라면 120g x 30개","spec":"120g x 30개","imageUrl":null,"bundlePrice":24990,"bundleCount":30,"unitPrice":900},"collectedCount":24,"myQuantity":0},
        {"product":{"id":134,"name":"동원EPA 참치150g x 10","spec":"150g x 10","imageUrl":null,"bundlePrice":23990,"bundleCount":10,"unitPrice":2400},"collectedCount":${4 + tuna},"myQuantity":$tuna}],
        "memberCount":3,"deliveryFee":3500,"deliveryDate":"2026-12-26","closesAt":"2026-12-26T00:00:00","isHost":false,"myOrderId":${if (tuna > 0) 51 else null}}""",
    )
    private val api = object : SplitRoomApi by unused() {
        override suspend fun getRooms(size: Int?, afterStatus: SplitRoomStatus?, afterId: Long?) = listOf(room)
        override suspend fun getRoom(roomId: Long) = room
        override suspend fun createRoom(body: CreateSplitRoomRequest) = room.also { sent += body }
        override suspend fun quote(roomId: Long, body: SplitQuoteRequest): SplitQuoteResponse {
            sent += body
            return json.decodeFromString("""{"items":[{"productId":134,"quantity":3,"unitPrice":2400,"amount":7200}],"itemsAmount":7200,"serviceFee":800,"deliveryFee":3500,"totalAmount":11500}""")
        }
        override suspend fun join(roomId: Long, body: JoinSplitRoomRequest): CreateOrderResponse {
            sent += body
            tuna = body.items.single().quantity
            return CreateOrderResponse(51)
        }
        override suspend fun changeItems(roomId: Long, body: ChangeSplitItemsRequest) = room.also { sent += body }
    }

    @Test fun `고른 상품만 보내고 상품마다 모인 수량을 읽는다`() = runTest {
        val repo = RemoteGroupBuyRepository(api, unused<OrderApi>(), unused<ProductRepository>(), MutableStateFlow(1L), backgroundScope)
        repo.refreshRooms().getOrThrow()
        assertEquals(listOf(6, 6), repo.rooms.value!!.single().items.map { it.remainingCount })

        repo.createRoom("라면과 참치", 1, listOf(124, 134)).getOrThrow()
        val item = repo.putSmallCart(1, mapOf(134L to 3)).getOrThrow()
        assertEquals(listOf("동원EPA 참치150g x 10" to 7_200), item.room.linesOf(item.quote).map { (p, line) -> p.fullName to line.amount })
        assertEquals(51L, repo.placeSmallOrder("대구 북구 가상로 1", LatLng(35.9, 128.6)).getOrThrow())
        assertNull(repo.smallCart.value)
        repo.rooms.value!!.single().let {
            assertEquals(mapOf(134L to 3), it.myQuantities)
            assertEquals(6, it.items[1].maxMyQuantity)
        }
        repo.changeMyQuantity(1, mapOf(124L to 2, 134L to 1)).getOrThrow()
        assertEquals(
            listOf(
                CreateSplitRoomRequest("라면과 참치", 1, listOf(124, 134)),
                SplitQuoteRequest(listOf(SplitItemRequest(134, 3))),
                JoinSplitRoomRequest(listOf(SplitItemRequest(134, 3)), "대구 북구 가상로 1", 35.9, 128.6),
                ChangeSplitItemsRequest(listOf(SplitItemRequest(124, 2), SplitItemRequest(134, 1))),
            ),
            sent,
        )
    }
}
