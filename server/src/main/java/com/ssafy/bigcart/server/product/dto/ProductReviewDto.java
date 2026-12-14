package com.ssafy.bigcart.server.product.dto;

/**
 * 상품 상세에 붙는 후기 한 개. JSON 필드 이름은 안드로이드 core 의 ReviewDto 와 같다.
 *
 * @param authorNickname 작성자 이름을 첫 글자만 남기고 가린 값 (예: "정○○")
 */
public record ProductReviewDto(
        long id,
        String authorNickname,
        int rating,
        String content) {
}
