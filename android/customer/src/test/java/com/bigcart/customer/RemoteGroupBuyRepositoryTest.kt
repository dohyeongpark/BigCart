package com.bigcart.customer

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.api.OrderApi
import com.bigcart.core.network.api.SplitRoomApi
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.CreateOrderResponse
import com.bigcart.core.network.dto.ChangeSplitItemsRequest
import com.bigcart.core.network.dto.CreateSplitRoomRequest
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.SplitProductDto
import com.bigcart.core.network.dto.SplitQuoteRequest
import com.bigcart.core.network.dto.SplitQuoteResponse
import com.bigcart.core.network.dto.SplitRoomDto
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitStore
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.remote.RemoteGroupBuyRepository
import com.bigcart.customer.ui.groupbuy.GroupBuyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.time.LocalDate

/** 소분 구매 저장소가 서버를 부르고 응답을 화면 모델로 옮기는지. 서버 응답은 [server] 에 "메서드 경로" 별로 적는다. */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteGroupBuyRepositoryTest {
    private val main = UnconfinedTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() = Dispatchers.resetMain()

    private val server = mutableMapOf<String, Pair<Int, String>>()
    private val sent = mutableListOf<String>()
    private val member = MutableStateFlow<Long?>(1)

    /** 방 목록 응답이 오는 사이에 일어난 일. 한 번만 실행한다. */
    private var duringRooms: suspend () -> Unit = {}
    private val json = NetworkModule.provideJson()

    private fun answer(request: String): String {
        sent += request
        val (code, body) = server[request.substringBefore(" {")] ?: (404 to """{"code":"NOT_FOUND","message":""}""")
        if (code >= 400) throw HttpException(Response.error<Any>(code, body.toResponseBody()))
        return body
    }
    private inline fun <reified T> get(path: String): T = json.decodeFromString(answer("GET $path"))
    private inline fun <reified B, reified T> send(request: String, body: B): T = json.decodeFromString(answer("$request ${json.encodeToString(body)}"))

    private val rooms = object : SplitRoomApi {
        override suspend fun getProducts(): List<SplitProductDto> = get("split-rooms/products")
        override suspend fun getRooms(): List<SplitRoomDto> {
            val list = get<List<SplitRoomDto>>("split-rooms")
            duringRooms.also { duringRooms = {} }()
            return list
        }
        override suspend fun getRoom(roomId: Long): SplitRoomDto = get("split-rooms/$roomId")
        override suspend fun createRoom(body: CreateSplitRoomRequest): SplitRoomDto = send("POST split-rooms", body)
        override suspend fun deleteRoom(roomId: Long) { answer("DELETE split-rooms/$roomId") }
        override suspend fun quote(roomId: Long, body: SplitQuoteRequest): SplitQuoteResponse = send("POST split-rooms/$roomId/quote", body)
        override suspend fun join(roomId: Long, body: JoinSplitRoomRequest): CreateOrderResponse = send("POST split-rooms/$roomId/orders", body)
        override suspend fun changeItems(roomId: Long, body: ChangeSplitItemsRequest): SplitRoomDto = send("PATCH split-rooms/$roomId/orders/me", body)
        override suspend fun leave(roomId: Long) { answer("DELETE split-rooms/$roomId/orders/me") }
    }
    private val orderApi = object : OrderApi {
        override suspend fun quote(body: QuoteRequest): QuoteResponse = error("쓰지 않음")
        override suspend fun createOrder(body: CreateOrderRequest): CreateOrderResponse = error("쓰지 않음")
        override suspend fun getMyOrders(): List<OrderSummaryDto> = get("orders")
        override suspend fun getOrder(orderId: Long): OrderDetailDto = get("orders/$orderId")
        override suspend fun cancelOrder(orderId: Long): OrderDetailDto = error("쓰지 않음")
    }

    private fun TestScope.repo() = RemoteGroupBuyRepository(
        rooms, orderApi, stores = { get<List<StoreDto>>("stores") }, member, TestScope(UnconfinedTestDispatcher(testScheduler)),
    )

    private fun room(id: Long, status: String = "OPEN", collected: Int = 24, host: Boolean = false, order: Long? = null, mine: Int = 0) =
        """{"id":$id,"title":"라면$id","status":"$status","store":{"id":1,"name":"코스트코 대구점"},
        "products":[{"product":{"id":124,"name":"농심 신라면 120g x 30개","spec":"120g x 30개","imageUrl":null,"bundlePrice":24990,"bundleCount":30,"unitPrice":900},"collectedCount":$collected,"myQuantity":$mine},
        {"product":{"id":134,"name":"동원EPA 참치150g x 10","spec":"150g x 10","imageUrl":null,"bundlePrice":23990,"bundleCount":10,"unitPrice":2400},"collectedCount":4,"myQuantity":0}],
        "memberCount":3,"deliveryFee":3500,"deliveryDate":"2026-12-26","closesAt":"2026-12-26T00:00:00","isHost":$host,"myOrderId":$order}"""

    private fun quote(quantity: Int, available: Boolean = true) =
        """{"items":[{"productId":124,"quantity":$quantity,"unitPrice":900,"amount":2700}],"itemsAmount":2700,"serviceFee":300,"deliveryFee":3500,"totalAmount":6500,"deliveryAvailable":$available,"deliveryUnavailableReason":null}"""

    private fun orders(vararg idAndStatus: Pair<Long, String>) = idAndStatus.joinToString(",", "[", "]") { (id, status) ->
        """{"id":$id,"storeName":"코스트코 대구점","status":"$status","totalAmount":6500,"createdAt":"2026-12-22T15:00:00","itemCount":1}"""
    }

    @Test fun `방 목록에서 방장·내 수량·배송일을 읽는다`() = runTest {
        server["GET split-rooms"] = 200 to "[${room(1, host = true)},${room(2, order = 51, mine = 3)},${room(3)}]"
        val repo = repo()
        repo.refresh().getOrThrow()
        val (host, joined, other) = repo.rooms.value
        assertTrue(host.isHost && host.isMine && !host.isJoined)
        assertEquals(3, joined.myQuantity)
        assertEquals(listOf(124L to 9, 134L to 6), joined.items.map { it.product.id to it.maxMyQuantity }) // 남은 6 + 내 몫 3
        assertEquals(LocalDate.of(2026, 12, 26), joined.deliveryDate)
        assertFalse(other.isMine)
        assertEquals(listOf("GET split-rooms"), sent) // 접수된 내 방이 없으면 주문 목록은 부르지 않는다
    }

    @Test fun `다 찬 내 방에만 내 주문의 상태를 붙인다`() = runTest {
        server["GET split-rooms"] = 200 to "[${room(1, "FULL", 30, order = 51, mine = 3)},${room(2, order = 52, mine = 1)},${room(3, "FULL", 30)}]"
        server["GET orders"] = 200 to orders(51L to "SHOPPING", 52L to "PLACED")
        val repo = repo()
        repo.refresh().getOrThrow()
        assertEquals(listOf(OrderStatus.SHOPPING, null, null), repo.rooms.value.map { it.orderStatus })
        assertEquals(listOf(true, false, true), repo.rooms.value.map { it.isFull })
    }

    @Test fun `만든 방은 서버에 저장되고 목록 맨 위에 온다`() = runTest {
        server["GET split-rooms"] = 200 to "[${room(1)}]"
        server["POST split-rooms"] = 200 to room(9, collected = 0, host = true)
        val repo = repo()
        repo.refresh()
        val product = SplitProduct(124, "농심 신라면 120g x 30개", "120g x 30개", 24_990, 30, 900)
        assertEquals(9L, repo.createRoom("라면", SplitStore(1, "코스트코 대구점"), listOf(product, product.copy(id = 134))).getOrThrow().id)
        assertEquals("""POST split-rooms {"title":"라면","storeId":1,"productIds":[124,134]}""", sent.last())
        assertEquals(listOf(9L, 1L), repo.rooms.value.map { it.id })
    }

    @Test fun `담고 결제하면 좌표와 함께 참여하고 장바구니를 비운다`() = runTest {
        server["GET split-rooms"] = 200 to "[${room(1)}]"
        server["POST split-rooms/1/quote"] = 200 to quote(3)
        server["POST split-rooms/1/orders"] = 200 to """{"orderId":51}"""
        val repo = repo()
        repo.refresh()
        assertEquals(6_500, repo.putSmallCart(1, mapOf(124L to 3)).getOrThrow().quote.total)
        server["GET split-rooms"] = 200 to "[${room(1, collected = 27, order = 51, mine = 3)}]"
        assertEquals(51L, repo.placeSmallOrder("대구 북구 가상로 1", LatLng(35.9, 128.6)).getOrThrow())
        assertTrue("""POST split-rooms/1/orders {"items":[{"productId":124,"quantity":3}],"address":"대구 북구 가상로 1","latitude":35.9,"longitude":128.6}""" in sent)
        assertNull(repo.smallCart.value)
        assertEquals(3, repo.rooms.value.single().myQuantity)
    }

    @Test fun `참여가 거절되면 담은 것을 그대로 두고 이유를 돌려준다`() = runTest {
        server["GET split-rooms"] = 200 to "[${room(1)}]"
        server["POST split-rooms/1/quote"] = 200 to quote(3)
        server["POST split-rooms/1/orders"] = 409 to """{"code":"SPLIT_QUANTITY_EXCEEDED","message":""}"""
        val repo = repo()
        repo.refresh()
        repo.putSmallCart(1, mapOf(124L to 3))
        val e = repo.placeSmallOrder("대구", LatLng(35.9, 128.6)).exceptionOrNull() as ApiException
        assertEquals(ApiErrorCode.SPLIT_QUANTITY_EXCEEDED, e.code)
        assertEquals(3, repo.smallCart.value?.quote?.quantities?.get(124))
    }

    @Test fun `수량 수정과 나가기 뒤에 방을 다시 받는다`() = runTest {
        server["GET split-rooms"] = 200 to "[${room(1, order = 51, mine = 3)}]"
        server["PATCH split-rooms/1/orders/me"] = 200 to room(1, collected = 26, order = 51, mine = 5)
        server["DELETE split-rooms/1/orders/me"] = 204 to ""
        val repo = repo()
        repo.refresh()
        assertEquals(5, repo.changeMyQuantity(1, mapOf(124L to 5, 134L to 1)).getOrThrow().myQuantity)
        assertEquals(listOf("""PATCH split-rooms/1/orders/me {"items":[{"productId":124,"quantity":5},{"productId":134,"quantity":1}]}""", "GET split-rooms"), sent.takeLast(2))
        server["GET split-rooms"] = 200 to "[${room(1, collected = 21)}]"
        repo.leave(1).getOrThrow()
        assertFalse(repo.rooms.value.single().isMine)
    }

    @Test fun `취소되어 방에서 빠진 주문도 이어서 볼 수 있다`() = runTest {
        server["GET split-rooms"] = 200 to "[${room(1, "FULL", 30, order = 51, mine = 3)}]"
        server["GET orders"] = 200 to orders(51L to "SHOPPING")
        val repo = repo()
        repo.refresh()
        server["GET orders/51"] = 200 to """{"id":51,"storeName":"코스트코 대구점","status":"CANCELED","items":[],"itemsAmount":0,"serviceFee":0,"deliveryFee":0,"totalAmount":0,"createdAt":"2026-12-22T15:00:00"}"""
        assertEquals(OrderStatus.CANCELED, repo.splitOrder(1).getOrThrow().status)
        assertEquals(ApiErrorCode.NOT_FOUND, (repo.splitOrder(2).exceptionOrNull() as ApiException).code)
    }

    @Test fun `목록을 받는 사이 방을 만들거나 계정이 바뀌면 낡은 목록을 쓰지 않고 다시 받는다`() = runTest {
        server["GET split-rooms"] = 200 to "[]"
        server["POST split-rooms"] = 200 to room(9, collected = 0, host = true)
        val repo = repo()
        duringRooms = {
            repo.createRoom("라면", SplitStore(1, "코스트코 대구점"), listOf(SplitProduct(124, "신라면", "", 24_990, 30, 900))).getOrThrow()
            server["GET split-rooms"] = 200 to "[${room(9, collected = 0, host = true)}]"
        }
        repo.refresh().getOrThrow()
        assertEquals(listOf(9L), repo.rooms.value.map { it.id })
        assertEquals(2, sent.count { it == "GET split-rooms" })

        duringRooms = { member.value = 2 }
        repo.refresh().getOrThrow()
        assertEquals(listOf(9L), repo.rooms.value.map { it.id })
        assertEquals(4, sent.count { it == "GET split-rooms" })
    }

    @Test fun `계정이 바뀌면 앞 사람의 방과 담은 것을 비운다`() = runTest {
        server["GET split-rooms"] = 200 to "[${room(1, host = true)}]"
        server["POST split-rooms/1/quote"] = 200 to quote(3)
        val repo = repo()
        repo.refresh()
        repo.putSmallCart(1, mapOf(124L to 3))
        member.value = 2
        assertTrue(repo.rooms.value.isEmpty())
        assertNull(repo.smallCart.value)
    }

    @Test fun `거절된 요청은 이유를 알리고 방을 다시 불러온다`() = runTest(main) {
        server["GET stores"] = 200 to "[]"
        server["GET split-rooms"] = 200 to "[${room(1)}]"
        server["POST split-rooms/1/quote"] = 409 to """{"code":"SPLIT_ROOM_CLOSED","message":""}"""
        val vm = GroupBuyViewModel(repo(), StoreSelection(), offlineCart())
        val shown = mutableListOf<String>()
        backgroundScope.launch { vm.messages.collect { shown += it } }
        vm.refreshRooms()
        assertFalse(vm.state.value.roomsLoading)
        vm.openQuantity(1)
        vm.setQuantity(124, 1)
        assertEquals(listOf(ApiErrorCode.SPLIT_ROOM_CLOSED.message), shown)
        assertEquals("GET split-rooms", sent.last())

        server["GET split-rooms"] = 500 to ""
        vm.refreshRooms()
        assertEquals(ApiErrorCode.INTERNAL_ERROR.message, vm.state.value.roomsError)
    }
}
