package com.bigcart.core.network.api

import com.bigcart.core.network.dto.AddressDto
import com.bigcart.core.network.dto.AddressRequest
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

/** 회원별 배송지(최대 10개). 고객만 쓰고 쇼퍼는 FORBIDDEN. 없거나 남의 배송지면 NOT_FOUND. */
interface AddressApi {
    /** 기본 배송지가 먼저, 나머지는 추가한 순서. */
    @GET("api/addresses")
    suspend fun getAddresses(): List<AddressDto>

    /** 첫 배송지는 기본 배송지가 된다. 10개가 차 있으면 ADDRESS_LIMIT_EXCEEDED. */
    @POST("api/addresses")
    suspend fun add(@Body body: AddressRequest): AddressDto

    @PUT("api/addresses/{addressId}")
    suspend fun update(@Path("addressId") addressId: Long, @Body body: AddressRequest): AddressDto

    /** 기본 배송지를 지우면 서버가 가장 먼저 추가한 배송지를 기본으로 정한다. */
    @DELETE("api/addresses/{addressId}")
    suspend fun delete(@Path("addressId") addressId: Long)

    @PUT("api/addresses/{addressId}/default")
    suspend fun setDefault(@Path("addressId") addressId: Long)
}
