package com.bigcart.customer

import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.groupbuy.toSplitProductOrNull
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.groupbuy.GroupBuyConfirm
import com.bigcart.customer.ui.groupbuy.GroupBuyPage
import com.bigcart.customer.ui.groupbuy.GroupBuyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 소분 구매 방 만들기: 매장·상품은 상품 API 값, "숫자 x 숫자" 상품만, 인원 설정 없음. */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupBuyCreateTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private class Products(var fail: Boolean = false) : ProductRepository {
        private val pages = listOf(
            listOf(ProductDto(1, "커클랜드 시그니춰 호두 1.36kg", "견과류", 15_490), ProductDto(124, "농심 신라면 120g x 30개", "라면", 24_990)),
            listOf(ProductDto(37, "매일 바이오 그릭요거트 무가당 플레인 400G X 6", "유제품", 21_990)),
        )
        override suspend fun getStores() = Result.success(
            listOf(StoreDto(1, "코스트코 대구점", "", 0.0, 0.0), StoreDto(2, "코스트코 대구혁신도시점", "", 0.0, 0.0)),
        )
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> =
            if (fail) Result.failure(RuntimeException("x"))
            else Result.success(PageResponse(pages[page], page, 2, 3, last = page == pages.lastIndex))
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = error("쓰지 않음")
    }

    @Test fun createsRoomFromApiStoreAndBundleProduct() = runTest(dispatcher) {
        val vm = GroupBuyViewModel(FakeGroupBuyRepository(Products(), {}), StoreSelection(), offlineCart())
        advanceUntilIdle()
        assertEquals(listOf("코스트코 대구점", "코스트코 대구혁신도시점"), vm.state.value.stores.map { it.name })

        // ＋ 는 매장 선택 없이 바로 방 만들기를 열고, 홈에서 고른 매장이 들어 있다.
        vm.startCreate()
        assertEquals(GroupBuyPage.Create, vm.state.value.page)
        assertEquals("코스트코 대구점", vm.state.value.form.store?.name)
        vm.changeStore()
        vm.selectStore(vm.state.value.stores[1])
        vm.openPick()
        assertTrue(vm.state.value.productsLoading)
        advanceUntilIdle()
        // 두 페이지를 모두 받고, 형식이 맞지 않는 호두는 빠진다.
        assertEquals(listOf(124L, 37L), vm.state.value.candidates.map { it.id })
        // 글자만 적으면 그대로이고, 돋보기를 눌러야 걸러진다. 칸을 비우면 전체로 돌아간다.
        vm.setQuery(" 400g ")
        assertEquals(2, vm.state.value.candidates.size)
        vm.search()
        assertEquals(listOf(37L), vm.state.value.candidates.map { it.id })
        vm.setQuery("")
        assertEquals(2, vm.state.value.candidates.size)
        vm.setQuery("400g")
        vm.search()
        assertEquals(listOf(37L), vm.state.value.candidates.map { it.id })

        // 상품을 여러 개 담을 수 있고, 담은 상품은 고르기 목록에서 빠진다. 잘못 담으면 뺀다.
        vm.pickProduct(vm.state.value.candidates.single())
        assertEquals(GroupBuyPage.Create, vm.state.value.page)
        vm.openPick()
        assertEquals(listOf(124L), vm.state.value.candidates.map { it.id })
        val ramen = vm.state.value.candidates.single()
        vm.pickProduct(ramen)
        assertEquals(listOf(37L, 124L), vm.state.value.form.products.map { it.id })
        vm.removeProduct(ramen)
        assertEquals(listOf(37L), vm.state.value.form.products.map { it.id })
        vm.pickProduct(ramen)
        vm.create()
        advanceUntilIdle()
        val room = (vm.state.value.page as GroupBuyPage.Published).room
        assertEquals("코스트코 대구혁신도시점", room.store.name)
        assertEquals(listOf(6 to 21_990, 30 to 24_990), room.items.map { it.product.bundleCount to it.product.bundlePrice })
        assertEquals("매일 바이오 그릭요거트 무가당 플레인 400G X 6", room.items[0].product.fullName)
    }

    @Test fun roomHoldsAtMostFiveProducts() = runTest(dispatcher) {
        val vm = GroupBuyViewModel(FakeGroupBuyRepository(Products(), {}), StoreSelection(), offlineCart())
        advanceUntilIdle()
        vm.startCreate()
        (1L..6L).forEach { vm.pickProduct(FakeGroupBuyData.ramen.copy(id = it)) }
        assertEquals((1L..5L).toList(), vm.state.value.form.products.map { it.id })
        assertFalse(vm.state.value.form.canAddProduct)
    }

    /** 상품이 둘인 방: 필요한 것만 고르고, 둘 다 다 차야 모집이 끝난다. */
    @Test fun picksSomeProductsAndRoomFillsWhenAllAreFull() = runTest(dispatcher) {
        val repo = FakeGroupBuyRepository(Products(), {}).also { it.serverScope = backgroundScope }
        val vm = GroupBuyViewModel(repo, StoreSelection(), offlineCart())
        val ramen = FakeGroupBuyData.ramen.id
        val yogurt = FakeGroupBuyData.yogurt.id
        fun room() = repo.room(3).getOrThrow()
        vm.openQuantity(3)
        advanceUntilIdle()
        assertFalse(vm.state.value.quoted) // 아무것도 고르지 않으면 담을 수 없다
        vm.setQuantity(ramen, 7)
        vm.setQuantity(yogurt, 1)
        vm.setQuantity(yogurt, 0)
        advanceUntilIdle()
        assertEquals(mapOf(ramen to 7), vm.state.value.quote?.quantities)
        assertTrue(vm.state.value.quoted)
        vm.putSmallCart {}
        advanceUntilIdle()
        repo.placeSmallOrder("대구", at).getOrThrow()
        // 라면은 12개가 다 찼지만 요거트가 남아 아직 모집 중이다.
        assertEquals(listOf(0, 4), room().items.map { it.remainingCount })
        assertFalse(room().isFull)

        vm.openEditQuantity(room())
        vm.setQuantity(ramen, 0)
        advanceUntilIdle()
        assertFalse(vm.state.value.quoted)
        vm.setQuantity(ramen, 7)
        vm.setQuantity(yogurt, 4)
        advanceUntilIdle()
        vm.ask(GroupBuyConfirm.EditQuantity)
        vm.confirmed()
        advanceUntilIdle()
        assertEquals(mapOf(ramen to 7, yogurt to 4), room().myQuantities)
        assertTrue(room().isFull)
    }

    @Test fun showsErrorThenRetries() = runTest(dispatcher) {
        val api = Products(fail = true)
        val vm = GroupBuyViewModel(FakeGroupBuyRepository(api, {}), StoreSelection(), offlineCart())
        advanceUntilIdle()
        vm.selectStore(vm.state.value.stores[0])
        vm.openPick()
        advanceUntilIdle()
        assertNotNull(vm.state.value.productsError)
        api.fail = false
        vm.openPick()
        advanceUntilIdle()
        assertEquals(null, vm.state.value.productsError)
        assertEquals(2, vm.state.value.candidates.size)
    }

    /** 500ml x 40 x 2팩은 80병이 아니라 2개로 나누고, 2개가 모이면 모집 완료다. */
    @Test fun roomFillsByTheNumberAfterTheLastX() = runTest(dispatcher) {
        val repo = FakeGroupBuyRepository(Products(), {})
        val water = ProductDto(5, "커클랜드 시그니춰먹는샘물 500ml x 40 x 2팩", "생수", 18_990)
            .toSplitProductOrNull(FakeGroupBuyData::unitPriceOf)!!
        assertEquals(9_500, water.unitPrice)
        val id = repo.createRoom("물", repo.stores().getOrThrow()[0], listOf(water)).getOrThrow().id
        fun n(quantity: Int) = mapOf(water.id to quantity)
        assertEquals(2, repo.room(id).getOrThrow().items.single().product.bundleCount)
        assertEquals(19_000, repo.quote(id, n(2)).getOrThrow().itemsAmount)
        assertTrue(repo.quote(id, n(3)).isFailure)
        repo.putSmallCart(id, n(1)).getOrThrow()
        repo.placeSmallOrder("대구", at).getOrThrow()
        assertEquals(1, repo.room(id).getOrThrow().items.single().remainingCount)
        repo.changeMyQuantity(id, n(2)).getOrThrow().let { assertTrue(it.isFull) }
    }

    /** 장바구니 배지는 다른 탭과 같은 장바구니 수량이고, 다른 곳에서 담거나 빼면 함께 바뀐다. */
    @Test fun cartBadgeFollowsTheSharedCart() = runTest(dispatcher) {
        val repo = FakeGroupBuyRepository(Products(), {})
        val cart = offlineCart()
        val vm = GroupBuyViewModel(repo, StoreSelection(), cart)
        backgroundScope.launch { vm.cartCount.collect {} }
        advanceUntilIdle()
        assertEquals(0, vm.cartCount.value)
        cart.add(124, "농심 신라면 120g x 30개", 24_990)
        cart.setQuantity(124, 3)
        advanceUntilIdle()
        assertEquals(3, vm.cartCount.value)
        // 소액 구매에 담은 것은 다른 탭처럼 이 숫자에 들어가지 않는다.
        repo.putSmallCart(1, ramen(2)).getOrThrow()
        advanceUntilIdle()
        assertEquals(3, vm.cartCount.value)
        cart.remove(124)
        advanceUntilIdle()
        assertEquals(0, vm.cartCount.value)
    }

    private val at = LatLng(35.9, 128.6)
    private fun ramen(quantity: Int) = mapOf(FakeGroupBuyData.ramen.id to quantity)

    @Test fun hostJoinsLikeOthersThenLeavesAndDeletesRoom() = runTest(dispatcher) {
        val repo = FakeGroupBuyRepository(Products(), {})
        val vm = GroupBuyViewModel(repo, StoreSelection(), offlineCart())
        advanceUntilIdle()
        val product = repo.products().getOrThrow().first { it.id == 37L }
        val id = repo.createRoom("요거트", vm.state.value.stores[0], listOf(product)).getOrThrow().id
        fun room() = repo.room(id).getOrThrow()

        // 참여하지 않은 방장의 [내 수량 고르기] 는 배송지·결제가 있는 수량 선택으로 간다.
        vm.openRoom(id)
        vm.openEditQuantity(room())
        advanceUntilIdle()
        assertEquals(GroupBuyPage.Quantity(id), vm.state.value.page)
        repo.putSmallCart(id, mapOf(37L to 2)).getOrThrow()
        repo.placeSmallOrder("대구", at).getOrThrow()

        vm.openRoom(id)
        vm.openEditQuantity(room())
        vm.setQuantity(37, 3)
        vm.ask(GroupBuyConfirm.EditQuantity)
        advanceUntilIdle()
        // 확인 창만 띄운 상태에서는 바뀌지 않는다.
        assertEquals(2, room().myQuantity)
        vm.confirmed()
        advanceUntilIdle()
        assertEquals(3, room().myQuantity)
        assertEquals(GroupBuyPage.Detail(id), vm.state.value.page)

        vm.ask(GroupBuyConfirm.Leave)
        vm.confirmed()
        advanceUntilIdle()
        assertEquals(0, room().items.single().collectedCount)
        assertTrue(room().isMine)

        vm.ask(GroupBuyConfirm.DeleteRoom)
        vm.confirmed()
        advanceUntilIdle()
        assertEquals(GroupBuyPage.List, vm.state.value.page)
        assertTrue(repo.rooms.first().none { it.id == id })
    }

    @Test fun participantChangesQuantityAfterOrder() = runTest(dispatcher) {
        val repo = FakeGroupBuyRepository(Products(), {}).also { it.serverScope = backgroundScope }
        assertTrue(repo.changeMyQuantity(1, ramen(2)).isFailure) // 참여 전
        repo.putSmallCart(1, ramen(1)).getOrThrow()
        repo.placeSmallOrder("대구", at).getOrThrow()
        assertEquals(5, repo.room(1).getOrThrow().items.single().collectedCount)

        // 라면 12개 중 다른 사람이 4개 → 나는 1~8개. 0개나 남의 방 삭제는 안 된다.
        assertEquals(6, repo.changeMyQuantity(1, ramen(2)).getOrThrow().items.single().collectedCount)
        assertTrue(repo.changeMyQuantity(1, ramen(9)).isFailure)
        assertTrue(repo.changeMyQuantity(1, emptyMap()).isFailure)
        assertTrue(repo.changeMyQuantity(1, mapOf(FakeGroupBuyData.yogurt.id to 1)).isFailure) // 이 방에 없는 상품
        assertTrue(repo.deleteRoom(1).isFailure)
        // 다 차면 접수되어 줄이지도 나가지도 못한다.
        assertTrue(repo.changeMyQuantity(1, ramen(8)).getOrThrow().isFull)
        assertTrue(repo.changeMyQuantity(1, ramen(2)).isFailure)
        assertTrue(repo.leave(1).isFailure)
    }
}
