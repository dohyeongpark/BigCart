package com.bigcart.core.network.api

import com.bigcart.core.network.TokenOwner
import com.bigcart.core.network.dto.CartItemDto
import com.bigcart.core.network.dto.CartQuantityRequest
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Tag

/** 회원별 장바구니. 고객만 쓰고 쇼퍼는 FORBIDDEN. 누구의 것인지는 서버가 토큰으로 정하므로 요청마다 [TokenOwner] 를 붙인다. */
interface CartApi {
    @GET("api/cart")
    suspend fun getCart(@Tag owner: TokenOwner): List<CartItemDto>

    /** 담기·수량 바꾸기(204). 없는 상품이나 푸드코트 메뉴면 NOT_FOUND, 1~999 밖이면 INVALID_INPUT. */
    @PUT("api/cart/{productId}")
    suspend fun setQuantity(@Tag owner: TokenOwner, @Path("productId") productId: Long, @Body body: CartQuantityRequest)

    /** 빼기(204). 담지 않은 상품이어도 성공한다. */
    @DELETE("api/cart/{productId}")
    suspend fun remove(@Tag owner: TokenOwner, @Path("productId") productId: Long)
}
