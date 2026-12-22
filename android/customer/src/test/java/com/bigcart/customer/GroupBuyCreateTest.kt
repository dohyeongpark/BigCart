package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.AddressDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.ui.groupbuy.GroupBuyConfirm
import com.bigcart.customer.ui.groupbuy.GroupBuyPage
import com.bigcart.customer.ui.groupbuy.GroupBuyViewModel
import com.bigcart.customer.ui.groupbuy.SmallCheckoutViewModel
import com.bigcart.customer.ui.groupbuy.SplitQuantityInput
import com.bigcart.customer.ui.groupbuy.parseSplitQuantity
import com.bigcart.customer.ui.order.ADDRESS_NOT_FOUND
import com.bigcart.customer.ui.order.CheckoutStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 소분 구매 탭과 소액 구매 주문서. 서버 규칙은 가짜 저장소가 흉내 낸다. */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupBuyCreateTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val point = LatLng(35.9, 128.6)
    private val home = AddressDto(1, "집", "41500", "대구 북구 예시로 24", "302호", isDefault = true)
    private val office = AddressDto(2, "직장", "41501", "서울 어딘가 1", "", isDefault = false)

    private fun repo() = FakeGroupBuyRepository({})
    private fun ramen(quantity: Int) = mapOf(9001L to quantity)
    private fun vm(repo: GroupBuyRepository) = GroupBuyViewModel(repo, StoreSelection(), offlineCart())

    /** 상품 목록이 실패할 수 있고, 견적에 받은 좌표를 적어 두는 저장소. */
    private class Spy(private val inner: GroupBuyRepository) : GroupBuyRepository by inner {
        var failProducts = false
        val points = mutableListOf<LatLng?>()
        var far: LatLng? = null
        override suspend fun products(): Result<List<SplitProduct>> =
            if (failProducts) Result.failure(ApiException(ApiErrorCode.INTERNAL_ERROR)) else inner.products()
        override suspend fun quote(roomId: Long, quantities: Map<Long, Int>, point: LatLng?): Result<SplitQuote> {
            points += point
            return inner.quote(roomId, quantities, point).map { if (point != null && point == far) it.copy(deliveryAvailable = false, deliveryUnavailableReason = "멀어요") else it }
        }
    }

    @Test fun createsRoomWithPickedProducts() = runTest(dispatcher) {
        val vm = vm(repo())
        advanceUntilIdle()
        // ＋ 는 매장 선택 없이 바로 방 만들기를 열고, 홈에서 고른 매장이 들어 있다.
        vm.startCreate()
        assertEquals("코스트코 대구점", vm.state.value.form.store?.name)
        assertFalse(vm.state.value.form.canCreate)
        vm.openPick()
        assertTrue(vm.state.value.productsLoading)
        advanceUntilIdle()
        assertEquals(listOf(9001L, 9002L), vm.state.value.candidates.map { it.id })
        // 글자만 적으면 그대로이고, 돋보기를 눌러야 걸러진다. 칸을 비우면 전체로 돌아간다.
        vm.setQuery(" 400G ")
        assertEquals(2, vm.state.value.candidates.size)
        vm.search()
        assertEquals(listOf(9002L), vm.state.value.candidates.map { it.id })
        vm.setQuery("")
        assertEquals(2, vm.state.value.candidates.size)

        // 고를 때마다 더해지고, 고른 상품은 목록에서 빠진다. 매장을 바꿔도 상품은 남는다.
        vm.pickProduct(vm.state.value.candidates[1])
        vm.openPick()
        vm.pickProduct(vm.state.value.candidates.single())
        assertEquals(listOf(9002L, 9001L), vm.state.value.form.products.map { it.id })
        vm.changeStore()
        vm.selectStore(vm.state.value.stores[1])
        vm.create()
        advanceUntilIdle()
        val room = (vm.state.value.page as GroupBuyPage.Published).room
        assertEquals("코스트코 대구혁신도시점", room.store.name)
        assertEquals(listOf(9002L to 6, 9001L to 12), room.items.map { it.product.id to it.totalCount })
        assertTrue(room.isHost)
        assertFalse(room.isJoined)
    }

    @Test fun removesPickedProductAndStopsAtTheLimit() = runTest(dispatcher) {
        val vm = vm(repo())
        advanceUntilIdle()
        vm.startCreate()
        val products = (1L..6L).map { FakeGroupBuyData.ramen.copy(id = it) }
        products.forEach(vm::pickProduct)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), vm.state.value.form.products.map { it.id })
        assertFalse(vm.state.value.form.canAddProduct)
        vm.removeProduct(products[1])
        assertEquals(listOf(1L, 3L, 4L, 5L), vm.state.value.form.products.map { it.id })
        assertTrue(vm.state.value.form.canAddProduct)
    }

    /** 상품이 여러 개인 방은 사고 싶은 것만 고르고, 하나도 고르지 않으면 담을 수 없다. */
    @Test fun picksOnlyWantedProductsInRoomWithSeveral() = runTest(dispatcher) {
        val repo = repo()
        val vm = vm(repo)
        vm.openQuantity(3); advanceUntilIdle()
        assertEquals(emptyMap<Long, Int>(), vm.state.value.quantities)
        assertFalse(vm.state.value.quoted)
        vm.setQuantity(9001, 1); advanceUntilIdle()
        assertTrue(vm.state.value.quoted)
        assertEquals(2_100, vm.state.value.quote?.itemsAmount)
        vm.setQuantity(9001, 0); advanceUntilIdle()
        assertNull(vm.state.value.quote)
        assertFalse(vm.state.value.quoted)
        // 상품이 하나인 방은 바로 1개부터 시작한다.
        vm.openQuantity(1); advanceUntilIdle()
        assertEquals(mapOf(9001L to 1), vm.state.value.quantities)
        assertTrue(vm.state.value.quoted)
    }

    /** 상품 하나가 다 모여도 나머지가 남아 있으면 모집 중이다. */
    @Test fun roomIsFullOnlyWhenEveryProductIs() = runTest(dispatcher) {
        val repo = repo().also { it.serverScope = backgroundScope }
        val id = repo.createRoom("라면과 요거트", 1, listOf(9001, 9002)).getOrThrow().id
        repo.putSmallCart(id, mapOf(9002L to 6)).getOrThrow()
        repo.placeSmallOrder(home.roadAddress, point).getOrThrow()
        assertFalse(repo.room(id).getOrThrow().isFull)
        assertTrue(repo.changeMyQuantity(id, mapOf(9001L to 13)).isFailure)
        val full = repo.changeMyQuantity(id, mapOf(9001L to 12, 9002L to 6)).getOrThrow()
        assertTrue(full.isFull)
        assertEquals(18, full.myQuantity)
    }

    @Test fun showsProductErrorThenRetries() = runTest(dispatcher) {
        val repo = Spy(repo()).apply { failProducts = true }
        val vm = vm(repo)
        vm.openPick(); advanceUntilIdle()
        assertNotNull(vm.state.value.productsError)
        repo.failProducts = false
        vm.openPick(); advanceUntilIdle()
        assertNull(vm.state.value.productsError)
        assertEquals(2, vm.state.value.candidates.size)
    }

    /** 방장도 참여자와 같은 길(장바구니 → 결제)로 참여하고, 그 뒤 수량을 바꾸거나 방을 지운다. */
    @Test fun hostJoinsChangesQuantityThenDeletesRoom() = runTest(dispatcher) {
        val repo = repo()
        val vm = vm(repo)
        advanceUntilIdle()
        val id = repo.createRoom("요거트", 1, listOf(9002)).getOrThrow().id
        repo.putSmallCart(id, mapOf(9002L to 2)).getOrThrow()
        repo.placeSmallOrder(home.roadAddress, point).getOrThrow()
        suspend fun room() = repo.room(id).getOrThrow()
        assertEquals(2, room().myQuantity)

        vm.openRoom(id)
        vm.openEditQuantity(room())
        vm.setQuantity(9002, 4)
        vm.ask(GroupBuyConfirm.EditQuantity)
        advanceUntilIdle()
        // 확인 창만 띄운 상태에서는 바뀌지 않는다.
        assertEquals(2, room().myQuantity)
        vm.confirmed(); advanceUntilIdle()
        assertEquals(4, room().myQuantity)
        assertEquals(4, room().items.single().collectedCount)
        assertEquals(6, room().items.single().maxMyQuantity)
        assertEquals(GroupBuyPage.Detail(id), vm.state.value.page)

        vm.ask(GroupBuyConfirm.DeleteRoom)
        vm.confirmed(); advanceUntilIdle()
        assertEquals(GroupBuyPage.List, vm.state.value.page)
        assertTrue(repo.rooms.value!!.none { it.id == id })
    }

    /** 수량 칸: 숫자만, 0 은 빈 칸, 최대 수량을 넘으면 최대 수량으로. */
    @Test fun typedQuantityStaysInRange() {
        fun ok(q: Int) = SplitQuantityInput(q, capped = false)
        assertEquals(ok(5), parseSplitQuantity("5", 8))
        assertEquals(ok(8), parseSplitQuantity("8", 8))
        assertEquals(ok(5), parseSplitQuantity("05", 8))
        assertEquals(ok(3), parseSplitQuantity("-3개", 8))
        assertEquals(ok(0), parseSplitQuantity("", 8))
        assertEquals(ok(0), parseSplitQuantity("00", 8))
        assertEquals(SplitQuantityInput(8, capped = true), parseSplitQuantity("9", 8))
        assertEquals(SplitQuantityInput(8, capped = true), parseSplitQuantity("99999999999", 8))
        // 그사이 방이 다 차 남은 수량이 0 이어도 0 개로 낮추지 않는다. 담기는 서버가 거절한다.
        assertEquals(ok(1), parseSplitQuantity("1", 0))
    }

    /** 칸을 비운 동안에는 금액이 없어 [담기] 가 꺼지고, 늦게 온 이전 견적도 쓰지 않는다. */
    @Test fun emptyQuantityHasNoQuote() = runTest(dispatcher) {
        val vm = vm(repo())
        advanceUntilIdle()
        vm.openQuantity(1)
        advanceUntilIdle()
        assertTrue(vm.state.value.quoted)
        vm.setQuantity(9001, 3)
        vm.setQuantity(9001, 0)
        advanceUntilIdle()
        assertFalse(vm.state.value.quoted)
        assertNull(vm.state.value.quote)
        vm.setQuantity(9001, 8)
        advanceUntilIdle()
        assertEquals(mapOf(9001L to 8), vm.state.value.quote?.quantities)
        assertTrue(vm.state.value.quoted)
    }

    @Test fun participantChangesQuantityThenLeaves() = runTest(dispatcher) {
        val repo = repo()
        repo.putSmallCart(1, ramen(1)).getOrThrow()
        repo.placeSmallOrder(home.roadAddress, point).getOrThrow()
        assertEquals(5, repo.room(1).getOrThrow().items.single().collectedCount)
        // 라면 12개 중 다른 사람이 4개 → 나는 1~8개. 0개나 남의 방 삭제는 안 된다.
        assertTrue(repo.changeMyQuantity(1, ramen(9)).isFailure)
        assertTrue(repo.changeMyQuantity(1, ramen(0)).isFailure)
        assertTrue(repo.deleteRoom(1).isFailure)
        assertEquals(6, repo.changeMyQuantity(1, ramen(2)).getOrThrow().items.single().collectedCount)

        val vm = vm(repo)
        vm.openRoom(1)
        vm.ask(GroupBuyConfirm.Leave)
        vm.confirmed(); advanceUntilIdle()
        val room = repo.room(1).getOrThrow()
        assertEquals(4, room.items.single().collectedCount)
        assertFalse(room.isMine)
        assertEquals(GroupBuyPage.Detail(1), vm.state.value.page)
    }

    /** 장바구니 배지는 다른 탭과 같은 장바구니 수량이고, 소액 구매에 담은 것은 들어가지 않는다. */
    @Test fun cartBadgeFollowsTheSharedCart() = runTest(dispatcher) {
        val repo = repo()
        val cart = offlineCart()
        val vm = GroupBuyViewModel(repo, StoreSelection(), cart)
        backgroundScope.launch { vm.cartCount.collect {} }
        advanceUntilIdle()
        assertEquals(0, vm.cartCount.value)
        cart.add(124, "농심 신라면 120g x 30개", 24_990)
        cart.setQuantity(124, 3)
        advanceUntilIdle()
        assertEquals(3, vm.cartCount.value)
        repo.putSmallCart(1, ramen(2)).getOrThrow()
        advanceUntilIdle()
        assertEquals(3, vm.cartCount.value)
        cart.remove(124)
        advanceUntilIdle()
        assertEquals(0, vm.cartCount.value)
    }

    @Test fun paysWithDefaultAddressAfterDeliveryCheck() = runTest(dispatcher) {
        val repo = Spy(repo())
        repo.putSmallCart(1, ramen(3)).getOrThrow()
        val vm = SmallCheckoutViewModel(repo, Addresses(home, office)) { point }
        assertFalse(vm.state.value.canPay)
        advanceUntilIdle()
        assertEquals("집", vm.state.value.address.selected?.label)
        assertEquals(point, repo.points.last())
        assertTrue(vm.state.value.canPay)

        vm.place(); advanceUntilIdle()
        assertNotNull(vm.state.value.placedOrderId)
        assertEquals(3, repo.room(1).getOrThrow().myQuantity)
        assertNull(repo.smallCart.value)
    }

    /** 20km 를 넘거나 좌표를 못 찾는 배송지로는 결제할 수 없고, 배송지를 바꾸면 다시 확인한다. */
    @Test fun blocksPaymentForFarOrUnknownAddress() = runTest(dispatcher) {
        val seoul = LatLng(37.5, 127.0)
        val repo = Spy(repo()).apply { far = seoul }
        repo.putSmallCart(1, ramen(3)).getOrThrow()
        val vm = SmallCheckoutViewModel(repo, Addresses(home, office)) { if ("서울" in it) seoul else if ("모름" in it) null else point }
        advanceUntilIdle()
        assertTrue(vm.state.value.canPay)

        vm.picker.open()
        assertEquals(CheckoutStep.AddressList, vm.picker.state.value.step)
        vm.picker.choose(vm.picker.state.value.items!!.first { it.label == "직장" })
        advanceUntilIdle()
        assertFalse(vm.state.value.canPay)
        assertEquals("멀어요", vm.state.value.quote?.deliveryUnavailableReason)
        vm.place(); advanceUntilIdle()
        assertNull(vm.state.value.placedOrderId)

        vm.picker.openNew()
        vm.picker.add("41502", "모름로 1", "", "")
        advanceUntilIdle()
        assertEquals("새 배송지", vm.state.value.address.selected?.label)
        assertEquals(ADDRESS_NOT_FOUND, vm.state.value.error)
        assertFalse(vm.state.value.canPay)

        // 고른 배송지를 지우면 기본 배송지로 돌아가 다시 확인한다.
        vm.picker.delete(vm.picker.state.value.selected!!)
        advanceUntilIdle()
        assertEquals("집", vm.state.value.address.selected?.label)
        assertTrue(vm.state.value.canPay)
    }
}
