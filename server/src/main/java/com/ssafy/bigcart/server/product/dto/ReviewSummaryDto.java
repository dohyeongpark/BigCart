package com.ssafy.bigcart.server.product.dto;

/**
 * A02 후기 요약. JSON 필드 이름은 안드로이드 core 의 ReviewSummaryDto 와 같다.
 * 값은 review_summary 캐시(ReviewSummaryService). analyzedCount 는 요약을 만들 때의 후기 수(based_on_count).
 *
 * @param features 제품 특징 두 문장. 줄바꿈으로 나눈다
 */
public record ReviewSummaryDto(
        String features,
        String recommendedFor,
        int analyzedCount) {
}
