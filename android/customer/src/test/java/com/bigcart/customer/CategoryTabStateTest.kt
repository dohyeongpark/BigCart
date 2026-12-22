package com.bigcart.customer

import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.category.CategoryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 다른 탭에 다녀오면 화면이 보던 카테고리로 select 를 다시 부른다. 그때 고른 하위 카테고리와 목록이 남아야 한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class CategoryTabStateTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val repo = Products()
    private fun vm() = CategoryViewModel(repo, CartRepository(EmptyCart), StoreSelection())

    @Test fun `돌아와서 같은 카테고리를 다시 고르면 하위 카테고리와 목록을 그대로 둔다`() = runTest(dispatcher) {
        val vm = vm()
        vm.select("간식"); vm.selectSub("견과류"); advanceUntilIdle()
        val before = vm.state.value
        val requests = repo.requested.size

        vm.select("간식"); advanceUntilIdle()

        assertEquals(before, vm.state.value)
        assertEquals("다시 받지 않는다", requests, repo.requested.size)
    }

    @Test fun `목록을 받는 중에 돌아와도 하위 카테고리가 풀리지 않는다`() = runTest(dispatcher) {
        val vm = vm()
        vm.select("간식"); vm.selectSub("견과류")
        vm.select("간식"); advanceUntilIdle()

        assertEquals("견과류", vm.state.value.sub)
        assertEquals("견과류", repo.requested.last())
        assertTrue(vm.state.value.products is UiState.Success)
    }

    @Test fun `처음 여는 전체와 실패한 카테고리는 목록을 받고 다른 카테고리는 하위 선택을 푼다`() = runTest(dispatcher) {
        val vm = vm()
        repo.fail = true
        vm.select(""); advanceUntilIdle()
        assertTrue(vm.state.value.products is UiState.Error)

        repo.fail = false
        vm.select(""); advanceUntilIdle()
        assertTrue(vm.state.value.products is UiState.Success)

        vm.select("간식"); vm.selectSub("견과류"); advanceUntilIdle()
        vm.select("유제품"); advanceUntilIdle()
        assertNull(vm.state.value.sub)
        assertEquals("유제품", repo.requested.last())
    }

    private class Products : ProductRepository {
        var fail = false
        val requested = mutableListOf<String?>()
        override suspend fun getStores(): Result<List<StoreDto>> = error("안 씀")
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = error("안 씀")
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> {
            requested += category
            if (fail) return Result.failure(IllegalStateException("네트워크 오류"))
            return Result.success(PageResponse(listOf(ProductDto(1, "상품", category ?: "전체", 1_000)), page, 20, 1, true))
        }
    }

    private object EmptyCart : CartDao {
        override fun observeAll(): Flow<List<CartItemEntity>> = flowOf(emptyList())
        override suspend fun getAll() = emptyList<CartItemEntity>()
        override suspend fun find(productId: Long): CartItemEntity? = null
        override suspend fun upsert(item: CartItemEntity) = Unit
        override suspend fun delete(productId: Long) = Unit
        override suspend fun clear() = Unit
    }
}
