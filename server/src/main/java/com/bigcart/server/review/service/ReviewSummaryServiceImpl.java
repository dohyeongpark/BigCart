package com.bigcart.server.review.service;

import com.bigcart.server.product.dto.ReviewSummaryDto;
import com.bigcart.server.review.domain.ReviewSummaryRule;
import com.bigcart.server.review.dto.ReviewSummaryRowDto;
import com.bigcart.server.review.mapper.ReviewSummaryMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class ReviewSummaryServiceImpl implements ReviewSummaryService {

    private static final Logger log = LoggerFactory.getLogger(ReviewSummaryServiceImpl.class);

    private final ReviewSummaryMapper mapper;
    private final ReviewSummaryGenerator generator;
    private final ReviewSummaryCallGuard guard;

    public ReviewSummaryServiceImpl(ReviewSummaryMapper mapper, ReviewSummaryGenerator generator,
                                    ReviewSummaryCallGuard guard) {
        this.mapper = mapper;
        this.generator = generator;
        this.guard = guard;
    }

    @Override
    public ReviewSummaryDto getSummary(long productId) {
        int reviewCount = mapper.countReviews(productId);
        if (reviewCount < ReviewSummaryRule.MIN_REVIEWS) {
            return null;
        }
        ReviewSummaryRowDto cached = mapper.selectByProductId(productId);
        try {
            if (generator.isDue(reviewCount, cached, mapper.selectState(productId))) {
                requestGeneration(productId);
            }
        } catch (RuntimeException e) {
            // 다시 만들지 판단하지 못해도(예: 상태 표를 읽지 못함) 상품 상세는 저장된 요약으로 답한다.
            log.warn("후기 요약 상태 확인 실패: productId={}, 사유={}", productId, e.toString());
        }
        return cached == null ? null
                : new ReviewSummaryDto(cached.getFeatures(), cached.getRecommendedFor(), cached.getBasedOnCount());
    }

    @Override
    public void reviewsChanged(long productId) {
        mapper.bumpChangeSeq(productId);
    }

    /**
     * 대기열에 넣는다. 이미 대기 중이거나 만드는 중인 상품은 넣지 않는다.
     * 대기열이 차서 넣지 못했거나 넣다가 실패해도 상품 상세 응답에는 영향을 주지 않는다(다음 상세 조회 때 다시 시도).
     */
    private void requestGeneration(long productId) {
        if (!guard.enter(productId)) {
            return;
        }
        try {
            generator.generate(productId);
        } catch (RuntimeException e) {
            guard.leave(productId);
            log.warn("후기 요약 생성 요청 실패: productId={}, 사유={}", productId, e.toString());
        }
    }
}
