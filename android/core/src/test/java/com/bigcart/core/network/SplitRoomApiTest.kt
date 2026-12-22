package com.bigcart.core.network

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.api.SplitRoomApi
import com.bigcart.core.network.dto.ChangeSplitItemsRequest
import com.bigcart.core.network.dto.CreateSplitRoomRequest
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.OrderSummaryDto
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
import org.junit.Assert.assertTrue
import org.junit.Test

/** 앱의 Retrofit 설정으로 나가는 소분 구매 요청이 서버 SplitRoomController 와 맞는지. 서버 대신 [respond] 가 답한다. */
class SplitRoomApiTest {
    private val sent = mutableListOf<String>()
    private var respond: Pair<Int, String> = 204 to ""
    private val json = NetworkModule.provideJson()

    private val api: SplitRoomApi = NetworkModule.provideSplitRoomApi(
        NetworkModule.provideRetrofit(
            OkHttpClient.Builder().addInterceptor { chain ->
                val r = chain.request()
                val body = Buffer().also { r.body?.writeTo(it) }.readUtf8()
                sent += "${r.method} ${r.url.encodedPath} $body".trim()
                Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(respond.first).message("")
                    .body(respond.second.toResponseBody()).build()
            }.build(),
            json,
        ),
    )

    private val product = """{"id":124,"name":"농심 신라면 120g x 30개","spec":"120g x 30개","imageUrl":null,"bundlePrice":24990,"bundleCount":30,"unitPrice":900}"""
    private val items = listOf(SplitItemRequest(124, 5))
    private fun room(mine: Int) = """{"id":3,"title":"라면","status":"OPEN","store":{"id":1,"name":"코스트코 대구점"},"products":[{"product":$product,"collectedCount":7,"myQuantity":$mine}],
        "memberCount":2,"deliveryFee":3500,"deliveryDate":"2026-12-26","closesAt":"2026-12-26T00:00:00","isHost":true,"myOrderId":${if (mine > 0) 41 else null}}"""

    @Test fun `서버의 경로와 본문으로 나가고 응답을 읽는다`() = runTest {
        api.deleteRoom(3)
        api.leave(3)
        respond = 200 to "[$product]"
        assertEquals(30, api.getProducts().single().bundleCount)
        respond = 200 to "[${room(0)}]"
        api.getRooms().single().let {
            assertEquals(SplitRoomStatus.OPEN, it.status)
            assertTrue(it.isHost)
            assertNull(it.myOrderId)
        }
        respond = 200 to room(5)
        assertEquals(41L, api.getRoom(3).myOrderId)
        api.createRoom(CreateSplitRoomRequest("라면", 1, listOf(124, 134)))
        assertEquals(5, api.changeItems(3, ChangeSplitItemsRequest(items)).products.single().myQuantity)
        respond = 200 to """{"items":[{"productId":124,"quantity":5,"unitPrice":900,"amount":4500}],"itemsAmount":4500,"serviceFee":500,"deliveryFee":3500,"totalAmount":8500,"deliveryAvailable":false,"deliveryUnavailableReason":"멀어요"}"""
        api.quote(3, SplitQuoteRequest(items))
        assertFalse(api.quote(3, SplitQuoteRequest(items, 35.9, 128.6)).deliveryAvailable)
        respond = 201 to """{"orderId":41}"""
        assertEquals(41L, api.join(3, JoinSplitRoomRequest(items, "대구 북구 가상로 1", 35.9, 128.6)).orderId)
        assertEquals(
            listOf(
                "DELETE /api/split-rooms/3",
                "DELETE /api/split-rooms/3/orders/me",
                "GET /api/split-rooms/products",
                "GET /api/split-rooms",
                "GET /api/split-rooms/3",
                """POST /api/split-rooms {"title":"라면","storeId":1,"productIds":[124,134]}""",
                """PATCH /api/split-rooms/3/orders/me {"items":[{"productId":124,"quantity":5}]}""",
                """POST /api/split-rooms/3/quote {"items":[{"productId":124,"quantity":5}]}""",
                """POST /api/split-rooms/3/quote {"items":[{"productId":124,"quantity":5}],"latitude":35.9,"longitude":128.6}""",
                """POST /api/split-rooms/3/orders {"items":[{"productId":124,"quantity":5}],"address":"대구 북구 가상로 1","latitude":35.9,"longitude":128.6}""",
            ),
            sent,
        )
    }

    @Test fun `소분 전용 오류 코드를 읽는다`() = runTest {
        respond = 409 to """{"code":"SPLIT_QUANTITY_EXCEEDED","message":"남은 수량보다 많아요."}"""
        val e = apiCall { api.changeItems(3, ChangeSplitItemsRequest(items)) }.exceptionOrNull() as ApiException
        assertEquals(ApiErrorCode.SPLIT_QUANTITY_EXCEEDED, e.code)
    }

    /** 주문 목록의 splitRoom 은 고객(모집 상태)과 쇼퍼(주문 상태)의 모양이 다르고, 일반 주문은 null 이다. */
    @Test fun `주문 응답의 소분 방을 읽는다`() {
        val customer = """{"id":41,"storeName":"코스트코 대구점","status":"PLACED","totalAmount":8500,"createdAt":"2026-12-22T14:00:00","itemCount":1,
            "splitRoom":{"roomId":3,"title":"라면","status":"OPEN","collectedCount":7,"totalCount":30}}"""
        assertEquals(7, json.decodeFromString<OrderSummaryDto>(customer).splitRoom?.collectedCount)
        val shopper = """{"id":41,"storeName":"코스트코 대구점","status":"PLACED","customerName":"김○○","itemCount":1,"createdAt":"2026-12-22T14:00:00",
            "splitRoom":{"roomId":3,"title":"라면","status":"PLACED","products":[{"productId":124,"productName":"농심 신라면 120g x 30개","bundlePrice":24990,"bundleCount":30}],
            "orders":[{"orderId":41,"customerName":"김○○","items":[{"productId":124,"productName":"농심 신라면 120g x 30개","quantity":5}],"address":"대구 북구","distanceFromStoreM":null,"status":"PLACED"}]}}"""
        val room = json.decodeFromString<ShopperOrderSummaryDto>(shopper).splitRoom!!
        assertEquals(OrderStatus.PLACED, room.status)
        assertEquals(24_990, room.products.single().bundlePrice)
        assertEquals(5, room.orders.single().items.single().quantity)
        assertNull(room.orders.single().distanceFromStoreM)
        assertNull(json.decodeFromString<OrderSummaryDto>(customer.replace(Regex(""""splitRoom":\{.*?\}"""), """"splitRoom":null""")).splitRoom)
    }

    /** 이전 서버는 시간 대신 시간대(slotId)를 준다. 그때도 앱이 멈추지 않고 날짜는 읽는다. */
    @Test fun `주문 응답의 희망 배송 시간을 읽고 이전 서버 응답도 받는다`() {
        fun customer(delivery: String) = json.decodeFromString<OrderSummaryDto>(
            """{"id":41,"storeName":"코스트코 대구점","status":"PLACED","totalAmount":8500,"createdAt":"2026-12-22T14:00:00","itemCount":1,$delivery"splitRoom":null}""",
        )
        fun shopper(delivery: String) = json.decodeFromString<ShopperOrderSummaryDto>(
            """{"id":41,"storeName":"코스트코 대구점","status":"PLACED","customerName":"김○○","itemCount":1,"createdAt":"2026-12-22T14:00:00",$delivery"splitRoom":null}""",
        )
        fun both(delivery: String) = listOf(customer(delivery).run { deliveryDate to deliveryTime }, shopper(delivery).run { deliveryDate to deliveryTime })

        assertEquals(List(2) { "2026-12-26" to "14:00" }, both(""""deliveryDate":"2026-12-26","deliveryTime":"14:00","""))
        assertEquals(List(2) { "2026-12-26" to null }, both(""""deliveryDate":"2026-12-26","slotId":"14-16","""))
        assertEquals(List(2) { null to null }, both(""""deliveryDate":null,"deliveryTime":null,"""))
        assertEquals(List(2) { null to null }, both(""))
    }
}
