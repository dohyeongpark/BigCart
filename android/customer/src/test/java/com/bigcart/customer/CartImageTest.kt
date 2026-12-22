package com.bigcart.customer

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 장바구니가 서버 상품 사진 주소(imageUrl)를 들고 있어 썸네일에 쓸 수 있는지. */
class CartImageTest {
    private val url = "https://www.costco.co.kr/medias/sys_master/images/h09/h49/9867687002142.jpg"

    @Test fun `담을 때 받은 사진 주소를 저장한다`() = runTest {
        val cart = offlineCart()
        cart.add(7, "삼겹살", 32_900, imageUrl = url)
        assertEquals(url, cart.items.first().single().imageUrl)
    }

    @Test fun `사진 주소 없이 더 담아도 기존 주소와 수량을 지킨다`() = runTest {
        val cart = offlineCart()
        cart.add(7, "삼겹살", 32_900, imageUrl = url)
        cart.add(7, "삼겹살", 32_900, quantity = 2) // 재주문처럼 사진 주소가 없는 경로
        val item = cart.items.first().single()
        assertEquals(url, item.imageUrl)
        assertEquals(3, item.quantity)
    }

    @Test fun `사진 주소가 없는 상품은 비워 둔다`() = runTest {
        val cart = offlineCart()
        cart.add(3, "그릭요거트", 7_980)
        assertNull(cart.items.first().single().imageUrl)
    }
}
