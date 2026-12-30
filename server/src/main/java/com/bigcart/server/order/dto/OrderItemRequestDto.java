package com.bigcart.server.order.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 주문할 품목 한 줄. 앱 OrderItemRequest 와 같은 모양이다. 가격·이름은 받지 않고 서버가 product 에서 읽는다.
 *
 * @param quantity 1~999. 금액 상한은 PriceCalculator.MAX_ITEM_AMOUNT 가 따로 막는다(ORDER_AMOUNT_LIMIT_EXCEEDED)
 */
public record OrderItemRequestDto(
        @NotNull Long productId,
        @NotNull @Positive @Max(999) Integer quantity) {
}
