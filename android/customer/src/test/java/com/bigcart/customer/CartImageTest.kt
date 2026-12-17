package com.bigcart.customer

import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 장바구니가 서버 상품 사진 주소(imageUrl)를 들고 있어 썸네일에 쓸 수 있는지. */
class CartImageTest {
    private val url = "https://www.costco.co.kr/medias/sys_master/images/h09/h49/9867687002142.jpg"

    @Test fun `담을 때 받은 사진 주소를 저장한다`() = runTest {
        val dao = MemCartDao()
        CartRepository(dao).add(7, 1, "삼겹살", 32_900, imageUrl = url)
        assertEquals(url, dao.find(7)!!.imageUrl)
    }

    @Test fun `사진 주소 없이 더 담아도 기존 주소와 수량을 지킨다`() = runTest {
        val dao = MemCartDao()
        val cart = CartRepository(dao)
        cart.add(7, 1, "삼겹살", 32_900, imageUrl = url)
        cart.add(7, 1, "삼겹살", 32_900, quantity = 2) // AI 장보기처럼 사진 주소가 없는 경로
        val item = dao.find(7)!!
        assertEquals(url, item.imageUrl)
        assertEquals(3, item.quantity)
    }

    @Test fun `사진 주소가 없는 상품은 비워 둔다`() = runTest {
        val dao = MemCartDao()
        CartRepository(dao).add(3, 1, "그릭요거트", 7_980)
        assertNull(dao.find(3)!!.imageUrl)
    }

    private class MemCartDao : CartDao {
        private val items = MutableStateFlow(emptyList<CartItemEntity>())
        override fun observeAll(): Flow<List<CartItemEntity>> = items
        override suspend fun getAll() = items.value
        override suspend fun find(productId: Long) = items.value.firstOrNull { it.productId == productId }
        override suspend fun upsert(item: CartItemEntity) { items.value = items.value.filter { it.productId != item.productId } + item }
        override suspend fun delete(productId: Long) { items.value = items.value.filter { it.productId != productId } }
        override suspend fun clear() { items.value = emptyList() }
    }
}
