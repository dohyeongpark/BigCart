package com.bigcart.customer

import com.bigcart.customer.data.cart.CartItemEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 장바구니 체크: 체크한 상품만 주문하고, 주문·선택 삭제 뒤에는 체크하지 않은 상품이 남는다. */
class CartSelectionTest {
    private val repo = offlineCart(
        listOf(
            CartItemEntity(1, 1, "베이글", 8_990, 1),
            CartItemEntity(2, 1, "특란", 9_490, 2),
            CartItemEntity(3, 1, "요거트", 7_980, 1),
        ),
    )

    @Test fun `처음에는 아무것도 체크하지 않는다`() = runTest {
        assertTrue(repo.selected.first().isEmpty())
    }

    @Test fun `체크한 상품만 주문 대상이다`() = runTest {
        repo.toggleSelected(2)
        repo.toggleSelected(3)
        assertEquals(setOf(2L, 3L), repo.getForOrder().map { it.productId }.toSet())
    }

    @Test fun `다시 누르면 체크가 풀린다`() = runTest {
        repo.toggleSelected(2)
        repo.toggleSelected(2)
        assertTrue(repo.selected.first().isEmpty())
    }

    @Test fun `주문이 끝나면 체크한 상품만 빠지고 나머지는 남는다`() = runTest {
        repo.setSelected(setOf(1L, 2L))
        assertTrue(repo.placeOrder(repo.getForOrder()) { Result.success(Unit) }.isSuccess)
        assertEquals(setOf(3L), repo.quantities().keys)
        assertTrue(repo.selected.first().isEmpty())
    }

    @Test fun `체크 없이 주문서로 오면 전체를 주문한다`() = runTest {
        assertEquals(3, repo.getForOrder().size)
    }

    @Test fun `선택 삭제는 체크한 상품만 지운다`() = runTest {
        repo.setSelected(setOf(3L))
        repo.removeSelected()
        assertEquals(setOf(1L, 2L), repo.quantities().keys)
    }

    @Test fun `X 나 수량 0 으로 지운 상품은 체크에서도 빠진다`() = runTest {
        repo.setSelected(setOf(1L, 3L))
        repo.remove(1)
        repo.setQuantity(3, 0)
        assertTrue(repo.selected.first().isEmpty())
    }
}
