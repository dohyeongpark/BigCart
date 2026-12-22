package com.ssafy.bigcart.server.review.dto;

/**
 * 모델이 만든 요약(구조화 응답을 검사하고 파싱한 값).
 *
 * @param features 제품 특징 두 문장. 줄바꿈으로 나눈다
 */
public record GeneratedSummaryDto(String features, String recommendedFor) {
}
