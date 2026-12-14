package com.ssafy.bigcart.server.review.dto;

/** 모델이 돌려준 3줄 요약(구조화 응답을 파싱한 값). */
public record GeneratedSummaryDto(String pros, String cons, String recommendedFor) {
}
