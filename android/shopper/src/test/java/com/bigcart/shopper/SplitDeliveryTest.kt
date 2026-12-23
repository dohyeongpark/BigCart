package com.bigcart.shopper

import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.fake.FakeShopperRepository
import com.bigcart.shopper.data.fake.FakeSplitDeliveryData
import com.bigcart.shopper.data.fake.FakeSplitDeliveryRepository
import com.bigcart.shopper.data.remote.RemoteSplitDeliveryRepository
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.receipt.ReceiptMatcher
import com.bigcart.shopper.ui.common.currentOrder
import com.bigcart.shopper.ui.common.buyText
import com.bigcart.shopper.ui.common.neighborhood
import com.bigcart.shopper.ui.common.onePerSplitRoom
import com.bigcart.shopper.ui.common.productsText
import com.bigcart.shopper.ui.common.shortProductName
import com.bigcart.shopper.ui.common.splitText
import com.bigcart.shopper.ui.receipt.receiptInputs
import com.bigcart.shopper.ui.receipt.toCheck
import com.bigcart.shopper.data.repository.SplitDelivery
import com.bigcart.shopper.ui.main.SplitDeliveryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** 소분 구매 배달: 출발하면 매장에서 가까운 순으로 한 곳씩 진행한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class SplitDeliveryTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun SplitDeliveryViewModel.rooms() = (state.value as UiState.Success<List<SplitDelivery>>).data
    private fun SplitDeliveryViewModel.ramen() = rooms().first { it.roomId == 1L }

    @Test fun `출발하면 매장에서 가까운 순으로 정렬되고 첫 곳부터 배달한다`() = runTest(dispatcher) {
        val vm = SplitDeliveryViewModel(FakeSplitDeliveryRepository())
        vm.load(); advanceUntilIdle()
        assertNull(vm.ramen().currentStop)
        assertEquals(listOf(5001L, 5002L, 5003L), vm.ramen().stops.map { it.orderId })

        vm.depart(1); advanceUntilIdle()
        assertEquals(OrderStatus.DELIVERING, vm.ramen().status)
        assertEquals(listOf(5002L, 5001L, 5003L), vm.ramen().stops.map { it.orderId })
        assertEquals(vm.ramen().stops.mapNotNull { it.distanceFromStoreM }.sorted(), vm.ramen().stops.mapNotNull { it.distanceFromStoreM })
        assertEquals(5002L, vm.ramen().currentStop?.orderId)
    }

    @Test fun `한 곳을 인증하면 다음 곳으로 넘어가고 모두 마치면 목록에서 빠진다`() = runTest(dispatcher) {
        val vm = SplitDeliveryViewModel(FakeSplitDeliveryRepository())
        vm.load(); advanceUntilIdle()
        vm.depart(1); advanceUntilIdle()
        for (id in listOf(5002L, 5001L, 5003L)) {
            assertEquals(id, vm.ramen().currentStop?.orderId)
            vm.doorDelivered(1, id, ByteArray(1)); advanceUntilIdle()
        }
        assertEquals(listOf(2L), vm.rooms().map { it.roomId })
        vm.load(); advanceUntilIdle()
        assertEquals(listOf(2L), vm.rooms().map { it.roomId })
    }

    @Test fun `출발 버튼을 연달아 눌러도 한 번만 처리한다`() = runTest(dispatcher) {
        val vm = SplitDeliveryViewModel(FakeSplitDeliveryRepository())
        vm.load(); advanceUntilIdle()
        vm.depart(1); vm.depart(1); advanceUntilIdle()
        assertEquals(OrderStatus.DELIVERING, vm.ramen().status)
        assertNull(vm.busyRoomId.value)
    }

    // ---------------- 서버 주문 응답을 방 단위로 묶기 ----------------

    /** 방 하나에 주문 셋(5001~5003)과 일반 주문들. 부른 요청을 적어 둔다. */
    private class Server(var status: OrderStatus, private val delegate: FakeShopperRepository = FakeShopperRepository()) : ShopperRepository by delegate {
        val calls = mutableListOf<String>()
        override suspend fun getMyOrders(): Result<List<ShopperOrderSummaryDto>> =
            Result.success(delegate.getMyOrders().getOrThrow() + listOf(5001L, 5002L, 5003L).map { FakeShopperData.summary(FakeShopperData.splitOrder(status, it)) })
        override suspend fun depart(orderId: Long): Result<ShopperOrderDetailDto> {
            calls += "depart $orderId"
            status = OrderStatus.DELIVERING
            return Result.success(FakeShopperData.splitOrder(status, orderId))
        }
    }

    @Test fun `같은 방의 주문은 한 줄로 합치고 상태는 방을 따른다`() = runTest(dispatcher) {
        val orders = Server(OrderStatus.DELIVERING).getMyOrders().getOrThrow()
        // 첫 집은 이미 마쳤어도 방은 아직 배달 중이다.
        assertEquals(OrderStatus.COMPLETED, orders.first { it.id == 5001L }.status)
        val rows = orders.onePerSplitRoom()
        assertEquals(orders.size - 2, rows.size)
        assertEquals(OrderStatus.DELIVERING, rows.single { it.splitRoom != null }.status)
        assertEquals("5·4·3개로 나누기", rows.single { it.splitRoom != null }.splitRoom!!.splitText)
        assertEquals(5002L, rows.single { it.splitRoom != null }.splitRoom!!.currentOrder?.orderId)
    }

    @Test fun `서버 목록에서 결제한 방만 배달 목록에 나온다`() = runTest(dispatcher) {
        val server = Server(OrderStatus.SHOPPING)
        val repo = RemoteSplitDeliveryRepository(server)
        assertEquals(emptyList<SplitDelivery>(), repo.getDeliveries().getOrThrow())

        server.status = OrderStatus.PAID
        val vm = SplitDeliveryViewModel(repo)
        vm.load(); advanceUntilIdle()
        assertEquals(3, vm.ramen().stops.size)
        vm.depart(1); advanceUntilIdle()
        // 방 전체가 출발하므로 요청은 한 번이다.
        assertEquals(listOf("depart 5001"), server.calls)
        assertEquals(5002L, vm.ramen().currentStop?.orderId)
    }

    /** 서버 ShopperOrderServiceImplTest 와 같은 예시다. */
    @Test fun `배송지는 동이나 길 이름까지만 적는다`() {
        assertEquals("대구 북구 침산동", neighborhood("대구 북구 침산동 12-3 2층"))
        assertEquals("대구 수성구 범어동", neighborhood("대구 수성구 범어동 ○○아파트 101동"))
        assertEquals("대구광역시 북구 침산로", neighborhood("대구광역시 북구 침산로 1 101동"))
        assertEquals("대구 수성구 달구벌대로", neighborhood(" 대구 수성구  달구벌대로 12, 101동 1001호"))
        assertEquals("경기 성남시 분당구 정자동", neighborhood("경기 성남시 분당구 정자동 5"))
        assertEquals("경북 경산시 하양읍 대학로", neighborhood("경북 경산시 하양읍 대학로 13"))
        assertEquals("대구 북구", neighborhood("대구 북구 123-4"))
        assertEquals("대구광역시 북구", neighborhood("대구광역시 북구"))
    }

    @Test fun `나눠 줄 상품 이름에서 규격을 뺀다`() {
        assertEquals("농심 신라면", shortProductName("농심 신라면 120g x 30개"))
        assertEquals("매운라면", shortProductName("매운라면 250 × 12"))
        assertEquals("무가당 그릭요거트", shortProductName("무가당 그릭요거트 400g x 6"))
        assertEquals("3겹 화장지", shortProductName("3겹 화장지 30롤"))
        // 규격을 이름에 붙여 쓴 상품(서버 카탈로그의 실제 이름)
        assertEquals("커클랜드 시그니춰 먹는 샘물", shortProductName("커클랜드 시그니춰 먹는 샘물2L x 6 x 6팩"))
        assertEquals("트레비 탄산수 레몬", shortProductName("트레비 탄산수 레몬 300mlx 30"))
        assertEquals("피지워터", shortProductName("피지워터 330ml X 24"))
        assertEquals("바나나", shortProductName(" 바나나 "))
        assertEquals("", shortProductName(""))
    }

    /** 상품이 여러 개인 방: 누구에게 무엇을 몇 개 줄지 상품마다 보여 준다. */
    @Test fun `상품이 여러 개인 방은 상품마다 나눌 수량을 옮긴다`() = runTest(dispatcher) {
        val order = FakeShopperData.splitOrder(OrderStatus.PAID, 5006, FakeSplitDeliveryData.duo)
        val repo = RemoteSplitDeliveryRepository(object : ShopperRepository by FakeShopperRepository() {
            override suspend fun getMyOrders() = Result.success(listOf(FakeShopperData.summary(order)))
        })
        assertEquals(FakeSplitDeliveryData.duo, repo.getDeliveries().getOrThrow().single())
        val room = order.splitRoom!!
        assertEquals("매운라면 250 × 12 외 1개", room.productsText)
        assertEquals("상품 2개를 1묶음씩 사서 2곳에 나누기", room.buyText)
        // 하나가 품절되면 남은 상품의 수량만 적는다.
        val left = room.copy(products = room.products.drop(1), orders = room.orders.map { o -> o.copy(items = o.items.filter { it.productId == 9002L }) })
        assertEquals("1묶음을 2·4개로 나누기", left.buyText)
        assertEquals(listOf(1 to 25_000, 1 to 21_990), order.receiptInputs().map { it.quantity to it.orderAmount })
        assertEquals(46_990, ReceiptMatcher.match(emptyList(), order.receiptInputs()).toCheck(order).orderTotal)
    }

    /** 영수증에는 참여자 몫이 아니라 묶음 하나가 찍힌다. */
    @Test fun `소분 구매 영수증은 묶음 하나의 가격과 대조한다`() {
        val order = FakeShopperData.splitOrder(OrderStatus.PAID)
        val input = order.receiptInputs().single()
        assertEquals(1, input.quantity)
        assertEquals(25_000, input.orderAmount)
        assertEquals(25_000, ReceiptMatcher.match(emptyList(), order.receiptInputs()).toCheck(order).orderTotal)
    }
}
