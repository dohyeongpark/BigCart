package com.bigcart.server.review.client;

import com.bigcart.server.review.dto.GeneratedSummaryDto;
import com.bigcart.server.review.dto.ReviewInputDto;
import java.util.List;

/** 후기 요약을 만드는 생성형 AI. 실제 구현은 OpenAI 호환 API 호출, 테스트는 가짜 구현을 쓴다. */
public interface ReviewSummaryClient {

    /**
     * 상품의 후기 목록을 제품 특징과 추천 대상으로 요약한다.
     *
     * @throws ReviewSummaryException 키가 없거나, 호출·응답 파싱에 실패했을 때
     */
    GeneratedSummaryDto summarize(String productName, List<ReviewInputDto> reviews);

    /**
     * 요약을 만들 수 있게 설정돼 있는지(API 키가 있는지). false 면 서버는 생성을 시작하지도 실패로 적지도 않는다.
     */
    default boolean isEnabled() {
        return true;
    }

    /** review_summary.model 에 남길 모델 이름. */
    String modelName();
}
