package com.bigcart.customer

import com.bigcart.ai.harness.Candidate
import com.bigcart.core.network.dto.LockerDto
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

/** AI 장보기 담기 버튼: 누르는 즉시 로컬 장바구니(cart_item)에 넣고, 다시 누르면 AI 가 담은 수량만 뺀다. */
@OptIn(ExperimentalCoroutinesApi::class)
class AiCartViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val dao = MemoryCartDao()
    private val cart = CartRepository(dao)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm() = AiCartViewModel(cart, StoreSelection(), Stores())
    private fun candidate(id: Long, qty: Int) = Candidate(productId = id, name = "상품$id", category = "", unitPrice = 1_000, quantity = qty, reason = "테스트")

    @Test fun `담기 버튼을 누르면 바로 장바구니에 들어간다`() = runTest(dispatcher) {
        val vm = vm()
        vm.add(candidate(7, 2)); advanceUntilIdle()
        assertEquals(2, dao.items.value[7]?.quantity)
        assertEquals("코스트코 대구점", vm.storeName.value)
    }

    @Test fun `담기를 취소하면 AI 가 담은 수량만 빼고 직접 담은 수량은 남긴다`() = runTest(dispatcher) {
        cart.add(7, 1, "상품7", 1_000, 1) // 사용자가 직접 담은 1개
        val vm = vm()
        vm.add(candidate(7, 2)); advanceUntilIdle()
        assertEquals(3, dao.items.value[7]?.quantity)
        vm.remove(candidate(7, 2)); advanceUntilIdle()
        assertEquals(1, dao.items.value[7]?.quantity)
    }

    @Test fun `AI 로만 담은 상품은 취소하면 장바구니에서 지운다`() = runTest(dispatcher) {
        val vm = vm()
        vm.add(candidate(9, 1)); advanceUntilIdle()
        vm.remove(candidate(9, 1)); advanceUntilIdle()
        assertNull(dao.items.value[9])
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
    override suspend fun getLockers(storeId: Long): Result<List<LockerDto>> = Result.success(emptyList())
    override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> =
        Result.failure(UnsupportedOperationException())
    override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = Result.failure(UnsupportedOperationException())
}
