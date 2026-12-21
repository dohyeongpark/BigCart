package com.bigcart.customer

import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 장바구니 체크: 체크한 상품만 주문하고, 주문·선택 삭제 뒤에는 체크하지 않은 상품이 남는다. */
class CartSelectionTest {
    private fun cart(): Pair<CartRepository, MemCartDao> {
        val dao = MemCartDao(
            listOf(
                CartItemEntity(1, 1, "베이글", 8_990, 1),
                CartItemEntity(2, 1, "특란", 9_490, 2),
                CartItemEntity(3, 1, "요거트", 7_980, 1),
            ),
        )
        return CartRepository(dao) to dao
    }

    @Test fun `처음에는 아무것도 체크하지 않는다`() {
        assertTrue(cart().first.selected.value.isEmpty())
    }

    @Test fun `체크한 상품만 주문 대상이다`() = runTest {
        val (repo, _) = cart()
        repo.toggleSelected(2)
        repo.toggleSelected(3)
        assertEquals(listOf(2L, 3L), repo.getForOrder().map { it.productId })
    }

    @Test fun `다시 누르면 체크가 풀린다`() {
        val (repo, _) = cart()
        repo.toggleSelected(2)
        repo.toggleSelected(2)
        assertTrue(repo.selected.value.isEmpty())
    }

    @Test fun `주문이 끝나면 체크한 상품만 빠지고 나머지는 남는다`() = runTest {
        val (repo, dao) = cart()
        repo.setSelected(setOf(1L, 2L))
        repo.removeOrdered()
        assertEquals(listOf(3L), dao.getAll().map { it.productId })
        assertTrue(repo.selected.value.isEmpty())
    }

    @Test fun `체크 없이 주문서로 오면 전체를 주문한다`() = runTest {
        val (repo, _) = cart()
        assertEquals(3, repo.getForOrder().size)
    }

    @Test fun `선택 삭제는 체크한 상품만 지운다`() = runTest {
        val (repo, dao) = cart()
        repo.setSelected(setOf(3L))
        repo.removeSelected()
        assertEquals(listOf(1L, 2L), dao.getAll().map { it.productId })
    }

    @Test fun `X 나 수량 0 으로 지운 상품은 체크에서도 빠진다`() = runTest {
        val (repo, _) = cart()
        repo.setSelected(setOf(1L, 3L))
        repo.remove(1)
        repo.setQuantity(3, 0)
        assertTrue(repo.selected.value.isEmpty())
    }

    private class MemCartDao(initial: List<CartItemEntity>) : CartDao {
        private val items = MutableStateFlow(initial)
        override fun observeAll(): Flow<List<CartItemEntity>> = items
        override suspend fun getAll() = items.value
        override suspend fun find(productId: Long) = items.value.firstOrNull { it.productId == productId }
        override suspend fun upsert(item: CartItemEntity) { items.value = items.value.filter { it.productId != item.productId } + item }
        override suspend fun delete(productId: Long) { items.value = items.value.filter { it.productId != productId } }
        override suspend fun clear() { items.value = emptyList() }
    }
}
