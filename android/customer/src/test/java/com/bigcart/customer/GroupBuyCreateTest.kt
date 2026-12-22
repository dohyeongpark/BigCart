package com.bigcart.customer

import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.groupbuy.GroupBuyPage
import com.bigcart.customer.ui.groupbuy.GroupBuyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
        val vm = GroupBuyViewModel(FakeGroupBuyRepository(Products()))
        advanceUntilIdle()
        assertEquals(listOf("코스트코 대구점", "코스트코 대구혁신도시점"), vm.state.value.stores.map { it.name })

        vm.startCreate()
        vm.selectStore(vm.state.value.stores[1])
        vm.openPick()
        assertTrue(vm.state.value.productsLoading)
        advanceUntilIdle()
        // 두 페이지를 모두 받고, 형식이 맞지 않는 호두는 빠진다.
        assertEquals(listOf(124L, 37L), vm.state.value.candidates.map { it.id })
        vm.search("400g")
        assertEquals(listOf(37L), vm.state.value.candidates.map { it.id })

        vm.addProducts(vm.state.value.candidates)
        vm.create()
        advanceUntilIdle()
        val room = (vm.state.value.page as GroupBuyPage.Published).room
        assertEquals("코스트코 대구혁신도시점", room.store.name)
        assertEquals(6, room.totalCount)
        assertEquals(21_990, room.mainProduct.bundlePrice)
        assertEquals("매일 바이오 그릭요거트 무가당 플레인 400G X 6", room.mainProduct.fullName)
    }

    @Test fun showsErrorThenRetries() = runTest(dispatcher) {
        val api = Products(fail = true)
        val vm = GroupBuyViewModel(FakeGroupBuyRepository(api))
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
}
