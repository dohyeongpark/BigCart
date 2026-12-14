package com.ssafy.bigcart.server.review.service;

import com.ssafy.bigcart.server.review.client.ReviewSummaryClient;
import com.ssafy.bigcart.server.review.client.ReviewSummaryException;
import com.ssafy.bigcart.server.review.config.ReviewSummaryAsyncConfig;
import com.ssafy.bigcart.server.review.dto.GeneratedSummaryDto;
import com.ssafy.bigcart.server.review.dto.ReviewInputDto;
import com.ssafy.bigcart.server.review.dto.ReviewSummaryRowDto;
import com.ssafy.bigcart.server.review.mapper.ReviewSummaryMapper;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 후기 요약을 만들어 review_summary 에 저장한다. 상품 상세 응답과 다른 스레드에서 돈다.
 * 실패하면 1회 재시도하고, 그래도 실패하면 저장하지 않고 로그만 남긴다(카드 숨김 유지).
 */
@Component
public class ReviewSummaryGenerator {

    private static final Logger log = LoggerFactory.getLogger(ReviewSummaryGenerator.class);

    /** 모델에 보내는 최근 후기 최대 수(명세 A02). */
    static final int MAX_INPUT_REVIEWS = 100;
    /** 첫 시도 + 재시도 1회. */
    static final int MAX_ATTEMPTS = 2;

    private final ReviewSummaryMapper mapper;
    private final ReviewSummaryClient client;
    /** 같은 상품의 요약을 동시에 두 번 만들지 않도록 진행 중인 상품 id. */
    private final Set<Long> inProgress = ConcurrentHashMap.newKeySet();

    public ReviewSummaryGenerator(ReviewSummaryMapper mapper, ReviewSummaryClient client) {
        this.mapper = mapper;
        this.client = client;
    }

    @Async(ReviewSummaryAsyncConfig.EXECUTOR)
    public void generate(long productId) {
        if (!inProgress.add(productId)) {
            return;
        }
        try {
            generateNow(productId);
        } finally {
            inProgress.remove(productId);
        }
    }

    /** 지금 스레드에서 바로 만든다. 성공하면 true. */
    boolean generateNow(long productId) {
        int reviewCount = mapper.countReviews(productId);
        if (reviewCount < ReviewSummaryServiceImpl.MIN_REVIEWS) {
            return false;
        }
        List<ReviewInputDto> reviews = mapper.selectRecentReviews(productId, MAX_INPUT_REVIEWS);
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                GeneratedSummaryDto summary = client.summarize(reviews);
                save(productId, reviewCount, summary);
                return true;
            } catch (ReviewSummaryException e) {
                log.warn("후기 요약 생성 실패 ({}/{}): productId={}, 사유={}",
                        attempt, MAX_ATTEMPTS, productId, e.getMessage());
            }
        }
        return false;
    }

    private void save(long productId, int reviewCount, GeneratedSummaryDto summary) {
        ReviewSummaryRowDto row = new ReviewSummaryRowDto();
        row.setProductId(productId);
        row.setPros(summary.pros());
        row.setCons(summary.cons());
        row.setRecommendedFor(summary.recommendedFor());
        row.setBasedOnCount(reviewCount);
        row.setModel(client.modelName());
        mapper.upsert(row);
    }
}
