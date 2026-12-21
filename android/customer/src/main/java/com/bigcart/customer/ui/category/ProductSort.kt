package com.bigcart.customer.ui.category

import com.bigcart.core.network.dto.ProductDto
import com.bigcart.customer.data.repository.ProductRepository

/**
 * 카테고리 탭 정렬 4가지(후기 수 정렬은 2026-12-21 요청으로 뺐다). [apiValue] 는 GET /api/products 의 sort 값으로 보낸다.
 *
 * TODO(B-서버): 서버 상품 목록이 아직 sort 를 받지 않는다(항상 누적 주문 수 내림차순, 20개씩).
 *  sort 값 이름과 "인기순" 기준(지금은 서버 기본 순서)을 정해 주면 맞춘다. TODO(명세 9장)
 * 서버가 sort 를 지원하기 전까지는 받아 온 목록을 앱에서 [applyTo] 로 다시 늘어놓는다(순서만 바꾸고 값은 그대로 표시).
 */
enum class ProductSort(val label: String, val apiValue: String) {
    Popular("인기순", "POPULAR"),
    PriceLow("낮은 가격순", "PRICE_ASC"),
    Sales("판매량순", "SALES"),
    PriceHigh("높은 가격순", "PRICE_DESC"),
    ;

    /** 같은 값끼리는 서버가 준 순서를 지킨다(sortedBy 는 안정 정렬). */
    fun applyTo(list: List<ProductDto>): List<ProductDto> = when (this) {
        Popular -> list
        PriceLow -> list.sortedBy { it.price }
        Sales -> list.sortedByDescending { it.orderCount }
        PriceHigh -> list.sortedByDescending { it.price }
    }
}

/** 한 번에 받는 페이지 수 상한(20개 x 50 = 1000개). 서버가 last 를 잘못 줘도 끝없이 돌지 않게. */
internal const val MAX_PRODUCT_PAGES = 50

/**
 * GET /api/products 를 0 페이지부터 last 가 올 때까지 이어 받아 하나의 목록으로 돌려준다.
 * 한 페이지라도 실패하면 실패를 돌려준다(일부만 보여 주지 않는다). 같은 id 는 한 번만 넣는다.
 */
suspend fun ProductRepository.getAllProducts(storeId: Long, category: String?, sort: String?): Result<List<ProductDto>> {
    val all = LinkedHashMap<Long, ProductDto>()
    var page = 0
    while (page < MAX_PRODUCT_PAGES) {
        val res = getProducts(storeId, category, null, page, sort).getOrElse { return Result.failure(it) }
        res.content.forEach { all.putIfAbsent(it.id, it) }
        if (res.last || res.content.isEmpty()) break
        page++
    }
    return Result.success(all.values.toList())
}

/** 카테고리 탭 상품 보기 방식: 2열 카드 / 한 줄 리스트. */
enum class ProductLayout { Grid, List }
