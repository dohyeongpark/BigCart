package com.ssafy.bigcart.server.shopper.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 영수증에서 확인한 품목 금액 입력(수정). */
public record ReceiptAmountRequestDto(
        @NotNull Long orderItemId,
        @NotNull @PositiveOrZero Integer amount) {
}
