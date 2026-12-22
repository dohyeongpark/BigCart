package com.ssafy.bigcart.server.splitroom.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 방에서 고른 상품 하나.
 *
 * @param quantity 낱개 수
 */
public record SplitItemRequestDto(@NotNull Long productId, @NotNull @Positive Integer quantity) {
}
