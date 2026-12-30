package com.bigcart.server.review.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.bigcart.server.global.validation.PlainMultilineText;
import com.bigcart.server.review.domain.ReviewContent;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 후기 작성 요청. 수령한 주문 품목 하나에 후기 하나만 쓸 수 있다.
 * 본문은 줄바꿈만 되는 여러 줄 글이고, 저장할 때 줄을 정리한 뒤 줄 수(ReviewContent.MAX_LINES)를 본다.
 */
public record ReviewCreateRequestDto(
        @Schema(description = "주문 상세 items[].orderItemId") @NotNull Long orderItemId,
        @NotNull @Min(1) @Max(5) Integer rating,
        @NotBlank @Size(max = ReviewContent.MAX_LENGTH) @PlainMultilineText String content) {
}
