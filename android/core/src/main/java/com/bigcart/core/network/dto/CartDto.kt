package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

/** GET /api/cart 의 상품 한 개(서버 CartItemDto). 상품 목록의 상품과 같은 모양에 수량이 더 있다. */
@Serializable
data class CartItemDto(
    val id: Long,
    val name: String,
    val category: String,
    /** 담을 때가 아니라 지금 상품 가격(원). 앱은 표시만 한다. */
    val price: Int,
    val imageUrl: String? = null,
    val unit: String? = null,
    val orderCount: Int = 0,
    val quantity: Int,
)

/** PUT /api/cart/{productId} 요청. 더할 수량이 아니라 최종 수량. */
@Serializable
data class CartQuantityRequest(val quantity: Int)

/** 장바구니 규칙. 서버 CartQuantityRequestDto(수량 1~999), CartService.MAX_KINDS(가짓수)와 같다. */
object CartRule {
    const val MAX_QUANTITY = 999

    /**
     * 담을 수 있는 상품 가짓수. 기기에서 먼저 막아 담자마자 알려 주려고 둔다(연결이 없어도 담을 수 있어서 서버에 물어볼 수 없다).
     * 서버 값이 달라지면 서버가 이긴다: 넘는 상품은 PUT 이 CART_FULL 로 거절되고 다음 동기화에서 빠진다.
     */
    const val MAX_KINDS = 100
}
