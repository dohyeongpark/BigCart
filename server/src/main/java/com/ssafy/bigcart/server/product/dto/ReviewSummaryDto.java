package com.ssafy.bigcart.server.product.dto;

/**
 * A02 후기 3줄 요약. JSON 필드 이름은 안드로이드 core 의 ReviewSummaryDto 와 같다.
 * TODO(SCRUM-31): A02 를 만들 때 review_summary 테이블 값으로 채운다. 지금은 상품 상세에서 항상 null.
 */
public record ReviewSummaryDto(
        String pros,
        String cons,
        String recommendedFor,
        int analyzedCount) {
}
