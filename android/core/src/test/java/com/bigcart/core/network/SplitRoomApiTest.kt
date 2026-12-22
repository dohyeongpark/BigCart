package com.bigcart.core.network

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.ChangeSplitItemsRequest
import com.bigcart.core.network.dto.CreateSplitRoomRequest
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.core.network.dto.SplitItemRequest
import com.bigcart.core.network.dto.SplitQuoteRequest
import com.bigcart.core.network.dto.SplitRoomStatus
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** 앱의 Retrofit 설정으로 나가는 소분 구매 요청과 응답이 서버 SplitRoomController 와 맞는지. JSON 은 서버 record 대로 적었다. */
class SplitRoomApiTest {
    private val sent = mutableListOf<String>()
    private var respond: Pair<Int, String> = 204 to ""

    private val api = NetworkModule.provideSplitRoomApi(
        NetworkModule.provideRetrofit(
            OkHttpClient.Builder().addInterceptor { chain ->
                val r = chain.request()
                val body = Buffer().also { r.body?.writeTo(it) }.readUtf8()
                sent += "${r.method} ${r.url.encodedPath} $body".trim()
                Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(respond.first).message("")
                    .body(respond.second.toResponseBody()).build()
            }.build(),
            NetworkModule.provideJson(),
        ),
    )

    private val product = """{"id":124,"name":"농심 신라면 120g x 30개","spec":"120g x 30개","imageUrl":null,"bundlePrice":24990,"bundleCount":30,"unitPrice":900}"""
    private val tuna = """{"id":134,"name":"동원EPA 참치150g x 10","spec":"150g x 10","imageUrl":null,"bundlePrice":23990,"bundleCount":10,"unitPrice":2400}"""
    private fun room(mine: Int, orderId: Long?) = """{"id":12,"title":"라면","status":"OPEN","store":{"id":1,"name":"코스트코 대구점"},"products":[{"product":$product,"collectedCount":24,"myQuantity":$mine},{"product":$tuna,"collectedCount":4,"myQuantity":0}],
        "memberCount":3,"deliveryFee":3500,"deliveryDate":"2026-12-26","closesAt":"2026-12-26T00:00:00","isHost":false,"myOrderId":$orderId}"""

    @Test fun `서버 SplitRoomController 의 경로와 본문으로 나간다`() = runTest {
        val items = listOf(SplitItemRequest(124, 3), SplitItemRequest(134, 1))
        api.deleteRoom(12)
        api.leave(12)
        respond = 200 to room(0, null)
        api.getRoom(12)
        api.createRoom(CreateSplitRoomRequest("라면", 1, listOf(124, 134)))
        api.changeItems(12, ChangeSplitItemsRequest(items))
        respond = 200 to """{"orderId":51}"""
        assertEquals(51L, api.join(12, JoinSplitRoomRequest(items, "대구 북구 가상로 1", 35.9, 128.6)).orderId)
        respond = 200 to """{"items":[{"productId":124,"quantity":3,"unitPrice":900,"amount":2700}],"itemsAmount":2700,"serviceFee":300,"deliveryFee":3500,"totalAmount":6500,"deliveryAvailable":true,"deliveryUnavailableReason":null}"""
        assertEquals(6_500, api.quote(12, SplitQuoteRequest(items)).totalAmount)
        api.quote(12, SplitQuoteRequest(items, 35.9, 128.6))
        assertEquals(
            listOf(
                "DELETE /api/split-rooms/12",
                "DELETE /api/split-rooms/12/orders/me",
                "GET /api/split-rooms/12",
                """POST /api/split-rooms {"title":"라면","storeId":1,"productIds":[124,134]}""",
                """PATCH /api/split-rooms/12/orders/me {"items":[{"productId":124,"quantity":3},{"productId":134,"quantity":1}]}""",
                """POST /api/split-rooms/12/orders {"items":[{"productId":124,"quantity":3},{"productId":134,"quantity":1}],"address":"대구 북구 가상로 1","latitude":35.9,"longitude":128.6}""",
                """POST /api/split-rooms/12/quote {"items":[{"productId":124,"quantity":3},{"productId":134,"quantity":1}]}""",
                """POST /api/split-rooms/12/quote {"items":[{"productId":124,"quantity":3},{"productId":134,"quantity":1}],"latitude":35.9,"longitude":128.6}""",
            ),
            sent,
        )
    }

    @Test fun `방과 나눌 상품 응답을 읽는다`() = runTest {
        respond = 200 to """[${room(3, 51)},${room(0, null)}]"""
        val (mine, other) = api.getRooms()
        assertEquals(SplitRoomStatus.OPEN, mine.status)
        assertEquals(listOf(30, 10), mine.products.map { it.product.bundleCount })
        assertEquals(listOf(24 to 3, 4 to 0), mine.products.map { it.collectedCount to it.myQuantity })
        assertFalse(mine.isHost)
        assertNull(other.myOrderId)
        respond = 200 to "[$product]"
        assertEquals(900, api.getProducts().single().unitPrice)
    }

    @Test fun `모집이 끝난 방은 전용 오류 코드로 읽는다`() = runTest {
        respond = 409 to """{"code":"SPLIT_ROOM_CLOSED","message":"모집이 끝난 방이에요."}"""
        assertEquals(ApiErrorCode.SPLIT_ROOM_CLOSED, (apiCall { api.leave(12) }.exceptionOrNull() as ApiException).code)
    }

    @Test fun `주문 응답에 붙은 소분 방을 읽고 일반 주문은 null 이다`() {
        val json = NetworkModule.provideJson()
        fun order(split: String) = """{"id":51,"storeName":"코스트코 대구점","status":"PLACED","receiveType":"DELIVERY","items":[],"itemsAmount":2700,"serviceFee":300,
            "deliveryFee":3500,"refundAmount":0,"totalAmount":6500,"createdAt":"2026-12-22T15:00:00","deliveryDate":"2026-12-26","slotId":null,"splitRoom":$split}"""
        val split = json.decodeFromString<OrderDetailDto>(order("""{"roomId":12,"title":"라면","status":"FULL","collectedCount":30,"totalCount":30,"closesAt":"2026-12-26T00:00:00"}""")).splitRoom!!
        assertEquals(SplitRoomStatus.FULL, split.status)
        assertEquals(30, split.totalCount)
        assertNull(json.decodeFromString<OrderDetailDto>(order("null")).splitRoom)

        val shopper = json.decodeFromString<ShopperOrderSummaryDto>(
            """{"id":51,"storeName":"코스트코 대구점","status":"PLACED","receiveType":"DELIVERY","customerName":"김○○","itemCount":1,"createdAt":"2026-12-22T15:00:00","destination":"대구 북구",
            "storeLatitude":35.9,"storeLongitude":128.6,"deliveryDate":"2026-12-26","slotId":null,"splitRoom":{"roomId":12,"title":"라면","status":"PLACED",
            "products":[{"productId":124,"productName":"신라면 120g x 30개","bundlePrice":24990,"bundleCount":30}],
            "orders":[{"orderId":51,"customerName":"김○○","items":[{"productId":124,"productName":"신라면 120g x 30개","quantity":30}],"address":"대구 북구","distanceFromStoreM":null,"status":"PLACED"}]}}""",
        ).splitRoom!!
        assertEquals(OrderStatus.PLACED, shopper.status)
        assertEquals(30, shopper.products.single().bundleCount)
        assertEquals(30, shopper.orders.single().items.single().quantity)
        assertNull(shopper.orders.single().distanceFromStoreM)
    }
}
