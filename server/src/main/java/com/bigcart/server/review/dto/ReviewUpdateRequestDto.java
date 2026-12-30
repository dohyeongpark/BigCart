package com.bigcart.server.review.dto;

import com.bigcart.server.global.validation.PlainMultilineText;
import com.bigcart.server.review.domain.ReviewContent;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 후기 수정 요청. 별점과 본문을 통째로 바꾼다. */
public record ReviewUpdateRequestDto(
        @NotNull @Min(1) @Max(5) Integer rating,
        @NotBlank @Size(max = ReviewContent.MAX_LENGTH) @PlainMultilineText String content) {
}
