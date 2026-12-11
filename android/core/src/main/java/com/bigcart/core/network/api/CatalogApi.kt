package com.bigcart.core.network.api

import com.bigcart.core.network.dto.CatalogResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/** A01 전용. 304 를 구분해야 해서 Response 로 감싼다. 대화 내용은 절대 보내지 않는다. */
interface CatalogApi {
    @GET("api/catalog")
    suspend fun getCatalog(@Query("version") version: Long?): Response<CatalogResponse>
}
