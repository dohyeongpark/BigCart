package com.ssafy.bigcart.server.review.service;

import com.ssafy.bigcart.server.product.dto.ReviewSummaryDto;
import com.ssafy.bigcart.server.review.dto.ReviewSummaryRowDto;
import com.ssafy.bigcart.server.review.mapper.ReviewSummaryMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class ReviewSummaryServiceImpl implements ReviewSummaryService {

    private static final Logger log = LoggerFactory.getLogger(ReviewSummaryServiceImpl.class);

    /** 이보다 후기가 적으면 요약하지 않는다(명세 A02: 한두 개 후기에 치우치지 않게). */
    static final int MIN_REVIEWS = 5;
    /** 마지막 요약 뒤로 후기가 이만큼 늘면 다시 만든다. */
    static final int REFRESH_STEP = 5;

    private final ReviewSummaryMapper mapper;
    private final ReviewSummaryGenerator generator;

    public ReviewSummaryServiceImpl(ReviewSummaryMapper mapper, ReviewSummaryGenerator generator) {
        this.mapper = mapper;
        this.generator = generator;
    }

    @Override
    public ReviewSummaryDto getSummary(long productId) {
        int reviewCount = mapper.countReviews(productId);
        if (reviewCount < MIN_REVIEWS) {
            return null;
        }
        ReviewSummaryRowDto cached = mapper.selectByProductId(productId);
        if (needsSummary(reviewCount, cached)) {
            requestGeneration(productId);
        }
        return cached == null ? null
                : new ReviewSummaryDto(cached.getPros(), cached.getCons(), cached.getRecommendedFor(),
                        cached.getBasedOnCount());
    }

    /**
     * 요약을 새로 만들어야 하는지. 후기가 5개 이상이고, 요약이 없거나 그 뒤로 후기가 5개 이상 늘었을 때다.
     * 상세 조회(큐에 넣을지)와 생성 작업(실행할 때 다시 확인)이 같이 쓴다.
     */
    static boolean needsSummary(int reviewCount, ReviewSummaryRowDto cached) {
        return reviewCount >= MIN_REVIEWS
                && (cached == null || reviewCount - cached.getBasedOnCount() >= REFRESH_STEP);
    }

    /** 생성 요청이 실패해도 상품 상세 응답에는 영향을 주지 않는다. */
    private void requestGeneration(long productId) {
        try {
            generator.generate(productId);
        } catch (RuntimeException e) {
            log.warn("후기 요약 생성 요청 실패: productId={}", productId, e);
        }
    }
}
