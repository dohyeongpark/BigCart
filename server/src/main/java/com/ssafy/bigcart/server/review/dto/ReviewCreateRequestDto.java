package com.ssafy.bigcart.server.review.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 후기 작성 요청. 수령한 주문 품목 하나에 후기 하나만 쓸 수 있다. */
public record ReviewCreateRequestDto(
        @Schema(description = "주문 상세 items[].orderItemId") @NotNull Long orderItemId,
        @NotNull @Min(1) @Max(5) Integer rating,
        @NotBlank @Size(max = 1000) String content) {
}
