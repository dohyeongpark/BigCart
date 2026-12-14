package com.bigcart.core.network.api

import com.bigcart.core.network.dto.LockerDto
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

    @GET("api/stores/{storeId}/lockers")
    suspend fun getLockers(@Path("storeId") storeId: Long): List<LockerDto>

    @GET("api/products")
    suspend fun getProducts(
        @Query("storeId") storeId: Long,
        // 앱 상위 탭(채소·과일 등 9개) 또는 하위 카테고리(product.category) 이름. 상위 탭이면 서버가 묶인 하위 카테고리를 모두 준다.
        // TODO(B-서버): 상품 목록 API 가 아직 없다. 상위 탭 이름을 받을지, 하위 카테고리 여러 개를 받을지 정해 주세요. TODO(명세 9장)
        @Query("category") category: String? = null,
        @Query("keyword") keyword: String? = null,
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 20,
    ): PageResponse<ProductDto>

    @GET("api/products/{productId}")
    suspend fun getProduct(@Path("productId") productId: Long): ProductDetailDto
}
