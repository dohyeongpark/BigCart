package com.ssafy.bigcart.server.review.service;

import com.ssafy.bigcart.server.product.dto.ReviewSummaryDto;

/** A02 후기 요약(제품 특징, 추천 대상). 상품 상세가 부른다. */
public interface ReviewSummaryService {

    /**
     * 캐시된 요약을 바로 돌려준다. 후기가 5개 미만이거나 요약이 아직 없으면 null(앱은 카드를 숨긴다).
     * 요약이 없거나 후기가 5개 이상 늘었으면 비동기로 다시 만든다(응답은 기다리지 않는다).
     */
    ReviewSummaryDto getSummary(long productId);
}
