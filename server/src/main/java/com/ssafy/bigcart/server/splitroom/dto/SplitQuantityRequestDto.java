package com.ssafy.bigcart.server.splitroom.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 수량 수정 요청.
 *
 * @param quantity 더할 수량이 아니라 최종 낱개 수
 */
public record SplitQuantityRequestDto(@NotNull @Positive Integer quantity) {
}
