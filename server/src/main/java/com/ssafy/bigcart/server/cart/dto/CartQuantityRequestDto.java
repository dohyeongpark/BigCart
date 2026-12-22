package com.ssafy.bigcart.server.cart.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 장바구니 상품의 수량 정하기.
 *
 * @param quantity 더할 수량이 아니라 최종 수량. 범위는 주문 품목(OrderItemRequestDto)과 같은 1~999
 */
public record CartQuantityRequestDto(@NotNull @Positive @Max(999) Integer quantity) {
}
