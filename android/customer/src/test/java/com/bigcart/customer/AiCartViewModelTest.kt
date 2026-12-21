package com.bigcart.customer

import com.bigcart.ai.harness.Candidate
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.fake.FakeData
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.ai.AiCartViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** AI 장보기 [모두 담기]/[선택한 것만 담기]: 넘겨받은 후보를 로컬 장바구니(cart_item)에 넣고, 이미 있으면 수량을 더한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class AiCartViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val dao = MemoryCartDao()
    private val cart = CartRepository(dao)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm() = AiCartViewModel(cart, StoreSelection(), Stores())
    private fun candidate(id: Long, qty: Int) = Candidate(productId = id, name = "상품$id", category = "", unitPrice = 1_000, quantity = qty, reason = "테스트")

    @Test fun `담기를 누르면 후보 전부가 장바구니에 들어가고 몇 개 담았는지 알려 준다`() = runTest(dispatcher) {
        val vm = vm()
        val messages = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messages.collect { messages += it } }
        vm.addAll(listOf(candidate(7, 2), candidate(8, 1))); advanceUntilIdle()
        assertEquals(2, dao.items.value[7]?.quantity)
        assertEquals(1, dao.items.value[8]?.quantity)
        assertEquals(listOf("2개를 장바구니에 담았어요"), messages)
        assertEquals("코스트코 대구점", vm.storeName.value)
    }

    @Test fun `이미 장바구니에 있는 상품은 수량을 더한다`() = runTest(dispatcher) {
        cart.add(7, 1, "상품7", 1_000, 1) // 사용자가 직접 담은 1개
        vm().addAll(listOf(candidate(7, 2))); advanceUntilIdle()
        assertEquals(3, dao.items.value[7]?.quantity)
    }

    @Test fun `후보의 사진 주소도 장바구니에 같이 담아 썸네일이 보이게 한다`() = runTest(dispatcher) {
        vm().addAll(listOf(candidate(7, 1).copy(imageUrl = "https://img.example/7.jpg"), candidate(8, 1))); advanceUntilIdle()
        assertEquals("https://img.example/7.jpg", dao.items.value[7]?.imageUrl)
        assertNull(dao.items.value[8]?.imageUrl)
    }

    @Test fun `빈 목록이면 아무것도 담지 않는다`() = runTest(dispatcher) {
        vm().addAll(emptyList()); advanceUntilIdle()
        assertNull(dao.items.value[7])
    }
}

private class MemoryCartDao : CartDao {
    val items = MutableStateFlow<Map<Long, CartItemEntity>>(emptyMap())
    override fun observeAll(): Flow<List<CartItemEntity>> = items.map { it.values.sortedBy(CartItemEntity::name) }
    override suspend fun getAll() = items.value.values.toList()
    override suspend fun find(productId: Long) = items.value[productId]
    override suspend fun upsert(item: CartItemEntity) { items.value = items.value + (item.productId to item) }
    override suspend fun delete(productId: Long) { items.value = items.value - productId }
    override suspend fun clear() { items.value = emptyMap() }
}

private class Stores : ProductRepository {
    override suspend fun getStores(): Result<List<StoreDto>> = Result.success(FakeData.stores)
    override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> =
        Result.failure(UnsupportedOperationException())
    override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = Result.failure(UnsupportedOperationException())
}
