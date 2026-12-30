package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.AddressDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.ui.groupbuy.GroupBuyConfirm
import com.bigcart.customer.ui.groupbuy.GroupBuyPage
import com.bigcart.customer.ui.groupbuy.GroupBuyUiState
import com.bigcart.customer.ui.groupbuy.GroupBuyViewModel
import com.bigcart.customer.ui.groupbuy.SmallCheckoutViewModel
import com.bigcart.customer.ui.order.ADDRESS_NOT_FOUND
import com.bigcart.customer.ui.order.CheckoutStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
    /** 화면의 금액이 지금 고른 수량의 금액이다. */
    private val GroupBuyUiState.quoted: Boolean get() = quote?.quantities == quantities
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

    /** 방장이 방을 만들면서 내 수량을 고르면, 만든 방의 그 수량이 소액 구매에 담기고 장바구니가 열린다. */
    @Test fun `방 제목에 줄바꿈이나 보이지 않는 글자가 있으면 서버에 보내지 않고 안내한다`() = runTest(dispatcher) {
        val inner = repo()
        val titles = mutableListOf<String>()
        val spy = object : GroupBuyRepository by inner {
            override suspend fun createRoom(title: String, storeId: Long, productIds: List<Long>): Result<SplitRoom> {
                titles += title
                return inner.createRoom(title, storeId, productIds)
            }
        }
        val vm = vm(spy)
        val toasts = toasts(vm)
        advanceUntilIdle()
        vm.startCreate()
        vm.openPick()
        advanceUntilIdle()
        vm.pickProduct(vm.state.value.candidates[0])

        // 폭 없는 공백은 붙여 넣으면 눈에 보이지 않은 채 들어온다.
        vm.setTitle("라면\u200B나눠요")
        vm.create()
        advanceUntilIdle()
        assertTrue(titles.isEmpty())
        assertEquals(listOf("방 제목에 쓸 수 없는 글자가 있어요. 보이지 않는 글자나 줄바꿈은 빼 주세요."), toasts)
        assertEquals(GroupBuyPage.Create, vm.state.value.page)
        assertFalse(vm.state.value.busy)

        // 고치면 만들어지고, 제목을 비워도 된다(서버가 기본 제목을 붙인다).
        vm.setTitle(" 라면 나눠요 ")
        vm.create()
        advanceUntilIdle()
        assertEquals(listOf("라면 나눠요"), titles)
        assertTrue(vm.state.value.page is GroupBuyPage.Published)
    }

    @Test fun createWithMyQuantityPutsItInSmallCart() = runTest(dispatcher) {
        val repo = repo()
        val vm = vm(repo)
        advanceUntilIdle()
        vm.startCreate()
        vm.openPick()
        advanceUntilIdle()
        vm.pickProduct(vm.state.value.candidates.first { it.id == 9001L })
        vm.openPick()
        vm.pickProduct(vm.state.value.candidates.first { it.id == 9002L })

        // 묶음 수량(라면 12개)보다 많이 고를 수 없고, 0 으로 내리면 고르지 않은 것이 된다.
        vm.setCreateQuantity(9001, 99)
        assertEquals(mapOf(9001L to 12), vm.state.value.form.myQuantities)
        vm.setCreateQuantity(9001, 2)
        vm.setCreateQuantity(9002, 1)
        vm.setCreateQuantity(9002, 0)
        assertEquals(ramen(2), vm.state.value.form.myQuantities)

        var cartOpened = false
        vm.create { cartOpened = true }
        advanceUntilIdle()
        val cart = repo.smallCart.value!!
        assertTrue(cart.room.isHost)
        assertEquals(ramen(2), cart.quote.quantities)
        assertEquals(GroupBuyPage.Detail(cart.room.id), vm.state.value.page)
        assertTrue(cartOpened)
        // 결제 전이라 아직 참여한 것은 아니다.
        assertFalse(vm.rooms.value!!.first { it.id == cart.room.id }.isJoined)
    }

    /** 고른 상품을 빼면 그 상품의 내 수량도 지워지고, 내 수량이 없으면 장바구니를 열지 않고 완료 화면을 보여 준다. */
    @Test fun createWithoutMyQuantityShowsPublished() = runTest(dispatcher) {
        val repo = repo()
        val vm = vm(repo)
        advanceUntilIdle()
        vm.startCreate()
        vm.openPick()
        advanceUntilIdle()
        val ramenProduct = vm.state.value.candidates.first { it.id == 9001L }
        vm.pickProduct(ramenProduct)
        vm.openPick()
        vm.pickProduct(vm.state.value.candidates.first { it.id == 9002L })
        vm.setCreateQuantity(9001, 3)
        vm.removeProduct(ramenProduct)
        assertTrue(vm.state.value.form.myQuantities.isEmpty())

        var cartOpened = false
        vm.create { cartOpened = true }
        advanceUntilIdle()
        assertTrue(vm.state.value.page is GroupBuyPage.Published)
        assertNull(repo.smallCart.value)
        assertFalse(cartOpened)
    }

    /** 하단 탭 "소분 구매"를 누르면 부르는 [GroupBuyViewModel.showList]. 어느 안쪽 화면에서든 방 목록이 된다. */
    @Test fun showListReturnsToRoomListFromAnyPage() = runTest(dispatcher) {
        val vm = vm(repo())
        advanceUntilIdle()
        val roomId = vm.rooms.value!!.first().id
        val opens = listOf<() -> Unit>(
            { vm.startCreate() }, { vm.changeStore() }, { vm.openPick() },
            { vm.openRoom(roomId) }, { vm.openQuantity(roomId) }, { vm.showJoined(roomId) },
        )
        opens.forEach { open ->
            open()
            advanceUntilIdle()
            assertTrue(vm.state.value.page != GroupBuyPage.List)
            vm.showList()
            assertEquals(GroupBuyPage.List, vm.state.value.page)
            assertFalse("목록에서 뒤로 가면 탭을 나간다", vm.back())
        }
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

    /** −, + 를 누르는 동안 담기 버튼은 꺼지지 않고 금액도 남아 있으며, 서버에는 마지막 수량만 묻는다. */
    @Test fun tappingQuantityKeepsTheScreenSteady() = runTest(dispatcher) {
        val repo = Spy(repo())
        val vm = vm(repo)
        vm.openQuantity(1); advanceUntilIdle()
        assertTrue(vm.state.value.canSubmit)
        val asked = repo.points.size
        val seen = mutableListOf<GroupBuyUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect { seen += it } }
        (2..6).forEach { vm.setQuantity(9001, it); advanceTimeBy(100) }
        assertEquals(6, vm.state.value.quantities[9001])
        advanceUntilIdle()
        assertTrue(seen.all { it.canSubmit && it.quote != null })
        assertEquals(asked + 1, repo.points.size)
        assertTrue(vm.state.value.quoted)
    }

    /** 새 금액이 오기 전에 담아도 지금 고른 수량이 담긴다. */
    @Test fun putsTheLatestQuantityBeforeTheNewPriceArrives() = runTest(dispatcher) {
        val repo = repo()
        val vm = vm(repo)
        vm.openQuantity(1); advanceUntilIdle()
        vm.setQuantity(9001, 3)
        assertFalse(vm.state.value.quoted)
        vm.putSmallCart {}; advanceUntilIdle()
        assertEquals(ramen(3), repo.smallCart.value?.quote?.quantities)
        assertEquals(6_300, repo.smallCart.value?.quote?.itemsAmount)
    }

    /** 다른 사람이 [taken] 만큼 먼저 산 것을, 방을 다시 받거나 요청이 거절될 때에야 알게 되는 저장소. */
    private class Crowded(private val inner: GroupBuyRepository) : GroupBuyRepository by inner {
        var taken = emptyMap<Long, Int>()
        override val rooms = MutableStateFlow(inner.rooms.value)
        private fun seen(room: SplitRoom) = room.copy(items = room.items.map { it.copy(collectedCount = it.collectedCount + (taken[it.product.id] ?: 0)) })
            .let { r -> if (r.items.all { it.remainingCount == 0 }) r.copy(status = SplitRoomStatus.FULL) else r }
        private fun error(roomId: Long, q: Map<Long, Int>): ApiErrorCode? {
            val room = seen(inner.rooms.value!!.first { it.id == roomId })
            return when {
                room.isFull -> ApiErrorCode.SPLIT_ROOM_CLOSED
                room.items.any { (q[it.product.id] ?: 0) > it.maxMyQuantity } -> ApiErrorCode.SPLIT_QUANTITY_EXCEEDED
                else -> null
            }
        }
        private suspend fun <T> checked(roomId: Long, q: Map<Long, Int>, block: suspend () -> Result<T>): Result<T> =
            error(roomId, q)?.let { Result.failure(ApiException(it)) } ?: block()
        override suspend fun refreshRooms() = inner.refreshRooms().onSuccess { rooms.value = inner.rooms.value?.map(::seen) }
        override suspend fun room(roomId: Long) = inner.room(roomId).map(::seen).onSuccess { r -> rooms.value = rooms.value?.map { if (it.id == roomId) r else it } }
        override suspend fun quote(roomId: Long, quantities: Map<Long, Int>, point: LatLng?) = checked(roomId, quantities) { inner.quote(roomId, quantities, point) }
        override suspend fun putSmallCart(roomId: Long, quantities: Map<Long, Int>) = checked(roomId, quantities) { inner.putSmallCart(roomId, quantities) }
        override suspend fun changeMyQuantity(roomId: Long, quantities: Map<Long, Int>) = checked(roomId, quantities) { inner.changeMyQuantity(roomId, quantities) }
        override suspend fun placeSmallOrder(address: String, point: LatLng, expectedAmount: Int?): Result<Long> {
            val item = inner.smallCart.value!!
            return checked(item.room.id, item.quote.quantities) { inner.placeSmallOrder(address, point, expectedAmount) }
        }
    }

    private suspend fun crowded() = Crowded(repo().also { it.refreshRooms().getOrThrow() })

    /** 받은 안내를 모은다. */
    private fun TestScope.toasts(vm: GroupBuyViewModel) = mutableListOf<String>().also { list -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messages.collect { list += it } } }

    @Test fun tooManyIsLoweredToTheMaximumWithOneNotice() = runTest(dispatcher) {
        val repo = crowded()
        val vm = vm(repo)
        val toasts = toasts(vm)
        vm.openQuantity(1); advanceUntilIdle()
        val max = repo.rooms.value!!.first { it.id == 1L }.items.single().remainingCount
        vm.setQuantity(9001, max + 5); advanceUntilIdle()
        assertEquals(ramen(max), vm.state.value.quantities)
        assertTrue(vm.state.value.quoted)
        assertEquals(listOf("매운라면 상품은 최대 ${max}개까지 고를 수 있어요."), toasts)
        // 최대 수량이 된 뒤에는 수량을 바꿔도 다시 뜨지 않는다.
        vm.setQuantity(9001, max - 1); advanceUntilIdle()
        vm.setQuantity(9001, max); advanceUntilIdle()
        assertEquals(1, toasts.size)
    }

    /** 고르는 사이 다른 사람이 먼저 샀다. 연달아 눌러도, 담기에서 거절돼도 안내는 한 번이다. */
    @Test fun quantityFollowsWhatOthersLeft() = runTest(dispatcher) {
        val repo = crowded()
        val vm = vm(repo)
        val toasts = toasts(vm)
        vm.openQuantity(1); advanceUntilIdle()
        val max = repo.rooms.value!!.first { it.id == 1L }.items.single().remainingCount
        vm.setQuantity(9001, max); advanceUntilIdle()
        repo.taken = ramen(max - 1)
        var done = false
        vm.putSmallCart { done = true }; advanceUntilIdle()
        assertFalse(done)
        assertEquals(ramen(1), vm.state.value.quantities)
        assertTrue(vm.state.value.quoted)
        assertEquals(listOf("매운라면 상품은 최대 1개까지 고를 수 있어요."), toasts)
    }

    /** 상품이 여러 개인 방에서 한 상품만 다 모이면 그 상품만 빼고 계속 고른다. */
    @Test fun soldOutProductIsRemovedWhileTheRoomIsOpen() = runTest(dispatcher) {
        val inner = repo()
        val id = inner.createRoom("라면과 요거트", 1, listOf(9001, 9002)).getOrThrow().id
        val repo = Crowded(inner)
        val vm = vm(repo)
        val toasts = toasts(vm)
        vm.openQuantity(id)
        vm.setQuantity(9001, 2)
        vm.setQuantity(9002, 1); advanceUntilIdle()
        repo.taken = ramen(12)
        vm.refreshRooms(); advanceUntilIdle()
        assertEquals(GroupBuyPage.Quantity(id), vm.state.value.page)
        assertEquals(mapOf(9002L to 1), vm.state.value.quantities)
        assertTrue(vm.state.value.quoted)
        assertEquals(listOf("매운라면 상품은 다 모여서 고를 수 없어요."), toasts)
    }

    /** 수량을 고르는 사이 모집이 끝나면, 목록을 다시 받았을 때든 버튼을 눌러 거절됐을 때든 방 상세로 가고 한 번만 알린다. */
    @Test fun closedRoomGoesToDetail() = runTest(dispatcher) {
        val triggers = listOf<(GroupBuyViewModel) -> Unit>({ it.refreshRooms() }, { it.setQuantity(9001, 2) }, { it.putSmallCart { error("담기면 안 된다") } })
        triggers.forEach { trigger ->
            val repo = crowded()
            val vm = vm(repo)
            val toasts = toasts(vm)
            vm.openQuantity(1); advanceUntilIdle()
            repo.taken = ramen(8)
            trigger(vm); advanceUntilIdle()
            assertEquals(GroupBuyPage.Detail(1), vm.state.value.page)
            assertTrue(vm.rooms.value!!.first { it.id == 1L }.isFull)
            assertFalse(vm.state.value.busy)
            assertEquals(listOf("모집이 끝난 방이에요."), toasts)
        }
    }

    /** 내가 수량을 늘려 방이 다 찬 것은 수정이 끝난 것이라 모집이 끝났다고 알리지 않는다. */
    @Test fun fillingTheRoomByMyEditIsNotAnError() = runTest(dispatcher) {
        val repo = repo().also { it.serverScope = backgroundScope }
        val id = repo.createRoom("요거트", 1, listOf(9002)).getOrThrow().id
        repo.putSmallCart(id, mapOf(9002L to 2)).getOrThrow()
        repo.placeSmallOrder(home.roadAddress, point).getOrThrow()
        val vm = vm(repo)
        val toasts = toasts(vm)
        vm.openEditQuantity(repo.room(id).getOrThrow())
        vm.setQuantity(9002, 6); advanceUntilIdle()
        vm.ask(GroupBuyConfirm.EditQuantity)
        vm.confirmed(); advanceUntilIdle()
        assertTrue(repo.room(id).getOrThrow().isFull)
        assertEquals(GroupBuyPage.Detail(id), vm.state.value.page)
        assertEquals(emptyList<String>(), toasts)
    }

    /** 담아 둔 사이 모집이 끝났다. 주문서를 열 때도, 결제를 누를 때도 방으로 보내고, 그 방은 상세로 열린다. */
    @Test fun checkoutLeavesClosedRoom() = runTest(dispatcher) {
        listOf(true, false).forEach { closedBeforeOpening ->
            val repo = crowded()
            repo.putSmallCart(1, ramen(2)).getOrThrow()
            if (closedBeforeOpening) repo.taken = ramen(8)
            val checkout = SmallCheckoutViewModel(repo, Addresses(home, office)) { point }
            val notices = mutableListOf<String>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { checkout.messages.collect { notices += it } }
            advanceUntilIdle()
            if (!closedBeforeOpening) {
                assertFalse(checkout.state.value.roomClosed)
                repo.taken = ramen(8)
                checkout.place(); advanceUntilIdle()
            }
            assertTrue(checkout.state.value.roomClosed)
            assertNull(checkout.state.value.placedOrderId)
            assertFalse(checkout.state.value.placing)
            assertEquals(emptyList<String>(), notices)

            val vm = vm(repo)
            val toasts = toasts(vm)
            vm.openQuantity(1, fromCart = true)
            assertEquals(GroupBuyPage.Detail(1), vm.state.value.page)
            advanceUntilIdle()
            assertEquals(listOf("모집이 끝난 방이에요."), toasts)
        }
    }

    @Test fun rapidTapsOverTheLimitNotifyOnce() = runTest(dispatcher) {
        val repo = crowded()
        val vm = vm(repo)
        val toasts = toasts(vm)
        vm.openQuantity(1); advanceUntilIdle()
        val max = repo.rooms.value!!.first { it.id == 1L }.items.single().remainingCount
        repo.taken = ramen(max - 1)
        (2..max).forEach { vm.setQuantity(9001, it) }
        advanceUntilIdle()
        assertEquals(ramen(1), vm.state.value.quantities)
        assertEquals(1, toasts.size)
    }

    /** 내 수량 수정은 이미 산 내 몫까지 고를 수 있다. */
    @Test fun editKeepsMyShareWhenOthersTakeTheRest() = runTest(dispatcher) {
        val inner = repo()
        val id = inner.createRoom("요거트", 1, listOf(9002)).getOrThrow().id
        inner.putSmallCart(id, mapOf(9002L to 2)).getOrThrow()
        inner.placeSmallOrder(home.roadAddress, point).getOrThrow()
        val repo = Crowded(inner)
        val vm = vm(repo)
        val toasts = toasts(vm)
        vm.openEditQuantity(repo.room(id).getOrThrow())
        vm.setQuantity(9002, 5); advanceUntilIdle()
        repo.taken = mapOf(9002L to 3)
        vm.ask(GroupBuyConfirm.EditQuantity)
        vm.confirmed(); advanceUntilIdle()
        assertEquals(GroupBuyPage.EditQuantity(id), vm.state.value.page)
        assertEquals(mapOf(9002L to 3), vm.state.value.quantities)
        assertEquals(1, toasts.size)
        vm.ask(GroupBuyConfirm.EditQuantity)
        vm.confirmed(); advanceUntilIdle()
        assertEquals(GroupBuyPage.Detail(id), vm.state.value.page)
        assertEquals(1, toasts.size)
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

    /** 방장은 참여한 뒤 나갈 수 없다. 수량 수정과 방 삭제는 된다. */
    @Test fun hostCannotLeave() = runTest(dispatcher) {
        val repo = repo()
        val room = repo.createRoom("라면 나눠요", FakeGroupBuyData.costco.id, listOf(9001L)).getOrThrow()
        repo.putSmallCart(room.id, ramen(2)).getOrThrow()
        repo.placeSmallOrder(home.roadAddress, point).getOrThrow()

        assertEquals(ApiErrorCode.FORBIDDEN, (repo.leave(room.id).exceptionOrNull() as ApiException).code)
        assertTrue(repo.room(room.id).getOrThrow().isJoined)
        assertTrue(repo.changeMyQuantity(room.id, ramen(1)).isSuccess)
        assertTrue(repo.deleteRoom(room.id).isSuccess)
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
