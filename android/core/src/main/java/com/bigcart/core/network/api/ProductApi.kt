package com.bigcart.core.network.api

import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.StoreDto
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface ProductApi {
    @GET("api/stores")
    suspend fun getStores(): List<StoreDto>

    @GET("api/products")
    suspend fun getProducts(
        @Query("storeId") storeId: Long,
        // 앱 상위 탭(채소·과일 등 9개) 또는 하위 카테고리(product.category) 이름. 상위 탭이면 서버가 묶인 하위 카테고리를 모두 준다
        // (서버 ProductServiceImpl.CATEGORY_TABS). 상품은 두 매장 공통이라 서버는 storeId 를 받기만 하고 거르지 않는다.
        @Query("category") category: String? = null,
        @Query("keyword") keyword: String? = null,
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 20,
        // TODO(B-서버): 정렬(POPULAR·PRICE_ASC·SALES·PRICE_DESC). 서버가 아직 받지 않아 무시된다. TODO(명세 9장)
        @Query("sort") sort: String? = null,
    ): PageResponse<ProductDto>

    @GET("api/products/{productId}")
    suspend fun getProduct(@Path("productId") productId: Long): ProductDetailDto
}
