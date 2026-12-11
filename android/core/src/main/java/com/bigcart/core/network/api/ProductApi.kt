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
        @Query("category") category: String? = null,
        @Query("keyword") keyword: String? = null,
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 20,
    ): PageResponse<ProductDto>

    @GET("api/products/{productId}")
    suspend fun getProduct(@Path("productId") productId: Long): ProductDetailDto
}
