package com.ssafy.bigcart.server.review.dto;

/** 요약 모델에 보내는 후기 한 개. 작성자 등 개인정보는 넣지 않는다(평점과 본문만). */
public record ReviewInputDto(int rating, String content) {
}
