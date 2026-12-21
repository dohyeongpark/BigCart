package com.bigcart.customer

import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.category.ProductSort
import com.bigcart.customer.ui.category.getAllProducts
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductSortTest {
    private fun p(id: Long, price: Int, orders: Int) = ProductDto(id, "상품$id", "간식", price, orderCount = orders)

    // 서버가 준 순서(인기순 기본)
    private val list = listOf(
        p(1, 9_000, orders = 50),
        p(2, 3_000, orders = 80),
        p(3, 9_000, orders = 80),
        p(4, 15_000, orders = 10),
    )

    private fun ids(sort: ProductSort) = sort.applyTo(list).map { it.id }

    @Test fun popularKeepsServerOrder() = assertEquals(listOf(1L, 2, 3, 4), ids(ProductSort.Popular))

    @Test fun priceLowAscendingAndStable() = assertEquals(listOf(2L, 1, 3, 4), ids(ProductSort.PriceLow))

    @Test fun priceHighDescendingAndStable() = assertEquals(listOf(4L, 1, 3, 2), ids(ProductSort.PriceHigh))

    @Test fun salesByOrderCountAndStable() = assertEquals(listOf(2L, 3, 1, 4), ids(ProductSort.Sales))

    @Test fun emptyListStaysEmpty() = ProductSort.entries.forEach { assertEquals(emptyList<ProductDto>(), it.applyTo(emptyList())) }

    @Test fun fourOptionsInMenuOrderWithoutReviewSort() = assertEquals(
        listOf("인기순", "낮은 가격순", "판매량순", "높은 가격순"),
        ProductSort.entries.map { it.label },
    )

    // ---- 전체 페이지 받기 ----

    /** [total] 개를 [size] 개씩 나눠 주는 가짜 저장소. [failAt] 페이지에서 실패. */
    private class Paged(val total: Int, val size: Int = 20, val failAt: Int? = null, val neverLast: Boolean = false) : ProductRepository {
        val requested = mutableListOf<Pair<Int, String?>>()
        override suspend fun getStores(): Result<List<StoreDto>> = error("안 씀")
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = error("안 씀")
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int) = error("sort 판을 불러야 한다")
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int, sort: String?): Result<PageResponse<ProductDto>> {
            requested += page to sort
            if (page == failAt) return Result.failure(IllegalStateException("네트워크 오류"))
            val from = page * size
            val content = (from until minOf(from + size, total)).map { ProductDto(it.toLong() + 1, "상품$it", "간식", 1_000) }
            val last = !neverLast && from + size >= total
            return Result.success(PageResponse(content, page, size, total.toLong(), last))
        }
    }

    @Test fun loadsEveryPageNotOnlyFirst20() = runTest {
        val repo = Paged(total = 45)
        val all = repo.getAllProducts(1, "간식", "PRICE_ASC").getOrThrow()
        assertEquals(45, all.size)
        assertEquals((1L..45L).toList(), all.map { it.id })
        assertEquals(listOf(0 to "PRICE_ASC", 1 to "PRICE_ASC", 2 to "PRICE_ASC"), repo.requested)
    }

    @Test fun exactMultipleStopsOnLastFlag() = runTest {
        val repo = Paged(total = 40)
        assertEquals(40, repo.getAllProducts(1, null, null).getOrThrow().size)
        assertEquals(2, repo.requested.size)
    }

    @Test fun emptyCategoryIsEmptyList() = runTest {
        assertEquals(emptyList<ProductDto>(), Paged(total = 0).getAllProducts(1, null, null).getOrThrow())
    }

    @Test fun anyPageFailureFailsWhole() = runTest {
        val r = Paged(total = 60, failAt = 1).getAllProducts(1, null, null)
        assertTrue(r.isFailure)
    }

    @Test fun stopsWhenServerNeverSaysLast() = runTest {
        val repo = Paged(total = 30, neverLast = true)
        assertEquals(30, repo.getAllProducts(1, null, null).getOrThrow().size)
        assertEquals(3, repo.requested.size) // 0,1 페이지 + 빈 2 페이지에서 멈춤
    }
}
