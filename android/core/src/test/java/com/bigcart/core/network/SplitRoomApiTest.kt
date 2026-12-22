package com.bigcart.core.network

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.api.SplitRoomApi
import com.bigcart.core.network.dto.CreateSplitRoomRequest
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.core.network.dto.SplitQuantityRequest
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
    private fun room(mine: String) = """{"id":3,"title":"라면","status":"OPEN","store":{"id":1,"name":"코스트코 대구점"},"product":$product,
        "memberCount":2,"collectedCount":7,"deliveryFee":3500,"deliveryDate":"2026-12-26","closesAt":"2026-12-26T00:00:00","isHost":true,$mine}"""

    @Test fun `서버의 경로와 본문으로 나가고 응답을 읽는다`() = runTest {
        api.deleteRoom(3)
        api.leave(3)
        respond = 200 to "[$product]"
        assertEquals(30, api.getProducts().single().bundleCount)
        respond = 200 to "[${room(""""myOrderId":null,"myQuantity":null""")}]"
        api.getRooms().single().let {
            assertEquals(SplitRoomStatus.OPEN, it.status)
            assertTrue(it.isHost)
            assertNull(it.myOrderId)
        }
        respond = 200 to room(""""myOrderId":41,"myQuantity":5""")
        assertEquals(41L, api.getRoom(3).myOrderId)
        api.createRoom(CreateSplitRoomRequest("라면", 1, 124))
        assertEquals(5, api.changeQuantity(3, SplitQuantityRequest(5)).myQuantity)
        respond = 200 to """{"quantity":5,"itemsAmount":4500,"serviceFee":500,"deliveryFee":3500,"totalAmount":8500,"deliveryAvailable":false,"deliveryUnavailableReason":"멀어요"}"""
        api.quote(3, SplitQuoteRequest(5))
        assertFalse(api.quote(3, SplitQuoteRequest(5, 35.9, 128.6)).deliveryAvailable)
        respond = 201 to """{"orderId":41}"""
        assertEquals(41L, api.join(3, JoinSplitRoomRequest(5, "대구 북구 가상로 1", 35.9, 128.6)).orderId)
        assertEquals(
            listOf(
                "DELETE /api/split-rooms/3",
                "DELETE /api/split-rooms/3/orders/me",
                "GET /api/split-rooms/products",
                "GET /api/split-rooms",
                "GET /api/split-rooms/3",
                """POST /api/split-rooms {"title":"라면","storeId":1,"productId":124}""",
                """PATCH /api/split-rooms/3/orders/me {"quantity":5}""",
                """POST /api/split-rooms/3/quote {"quantity":5}""",
                """POST /api/split-rooms/3/quote {"quantity":5,"latitude":35.9,"longitude":128.6}""",
                """POST /api/split-rooms/3/orders {"quantity":5,"address":"대구 북구 가상로 1","latitude":35.9,"longitude":128.6}""",
            ),
            sent,
        )
    }

    @Test fun `소분 전용 오류 코드를 읽는다`() = runTest {
        respond = 409 to """{"code":"SPLIT_QUANTITY_EXCEEDED","message":"남은 수량보다 많아요."}"""
        val e = apiCall { api.changeQuantity(3, SplitQuantityRequest(9)) }.exceptionOrNull() as ApiException
        assertEquals(ApiErrorCode.SPLIT_QUANTITY_EXCEEDED, e.code)
    }

    /** 주문 목록의 splitRoom 은 고객(모집 상태)과 쇼퍼(주문 상태)의 모양이 다르고, 일반 주문은 null 이다. */
    @Test fun `주문 응답의 소분 방을 읽는다`() {
        val customer = """{"id":41,"storeName":"코스트코 대구점","status":"PLACED","totalAmount":8500,"createdAt":"2026-12-22T14:00:00","itemCount":1,
            "splitRoom":{"roomId":3,"title":"라면","status":"OPEN","collectedCount":7,"totalCount":30}}"""
        assertEquals(7, json.decodeFromString<OrderSummaryDto>(customer).splitRoom?.collectedCount)
        val shopper = """{"id":41,"storeName":"코스트코 대구점","status":"PLACED","customerName":"김○○","itemCount":1,"createdAt":"2026-12-22T14:00:00",
            "splitRoom":{"roomId":3,"title":"라면","productName":"농심 신라면 120g x 30개","status":"PLACED","bundlePrice":24990,"bundleCount":30,
            "orders":[{"orderId":41,"customerName":"김○○","quantity":5,"address":"대구 북구","distanceFromStoreM":null,"status":"PLACED"}]}}"""
        val room = json.decodeFromString<ShopperOrderSummaryDto>(shopper).splitRoom!!
        assertEquals(OrderStatus.PLACED, room.status)
        assertNull(room.orders.single().distanceFromStoreM)
        assertNull(json.decodeFromString<OrderSummaryDto>(customer.replace(Regex(""""splitRoom":\{.*?\}"""), """"splitRoom":null""")).splitRoom)
    }
}
