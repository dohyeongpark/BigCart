package com.ssafy.bigcart.server.review.service;

import com.ssafy.bigcart.server.review.client.ReviewSummaryClient;
import com.ssafy.bigcart.server.review.client.ReviewSummaryException;
import com.ssafy.bigcart.server.review.config.ReviewSummaryAsyncConfig;
import com.ssafy.bigcart.server.review.dto.GeneratedSummaryDto;
import com.ssafy.bigcart.server.review.dto.ReviewInputDto;
import com.ssafy.bigcart.server.review.dto.ReviewSummaryRowDto;
import com.ssafy.bigcart.server.review.mapper.ReviewSummaryMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 후기 요약을 만들어 review_summary 에 저장한다. 상품 상세 응답과 다른 스레드에서 돈다.
 * 실패하면 1회 재시도하고, 그래도 실패하면 저장하지 않고 로그만 남긴다(카드 숨김 유지). 그 상품은 10분 동안 다시 만들지 않는다.
 */
@Component
public class ReviewSummaryGenerator {

    private static final Logger log = LoggerFactory.getLogger(ReviewSummaryGenerator.class);

    /** 모델에 보내는 최근 후기 최대 수(명세 A02). */
    static final int MAX_INPUT_REVIEWS = 100;
    /** 첫 시도 + 재시도 1회. */
    static final int MAX_ATTEMPTS = 2;
    /** 두 번 다 실패한 상품은 이만큼 모델을 다시 부르지 않는다. 상세를 열 때마다 실패 호출이 반복되지 않게 한다. */
    static final Duration FAILURE_BACKOFF = Duration.ofMinutes(10);

    private final ReviewSummaryMapper mapper;
    private final ReviewSummaryClient client;
    /** 같은 상품의 요약을 동시에 두 번 만들지 않도록 진행 중인 상품 id. */
    private final Set<Long> inProgress = ConcurrentHashMap.newKeySet();
    /** 마지막으로 실패한 시각(상품 id → 시각). 성공하면 지운다. 서버를 다시 켜면 사라진다. */
    private final Map<Long, Instant> failedAt = new ConcurrentHashMap<>();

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

    /** 지금 스레드에서 바로 만든다. 만들어 저장했으면 true, 건너뛰었거나 실패하면 false. */
    boolean generateNow(long productId) {
        Instant lastFailure = failedAt.get(productId);
        if (lastFailure != null && Instant.now().isBefore(lastFailure.plus(FAILURE_BACKOFF))) {
            return false;
        }
        int reviewCount = mapper.countReviews(productId);
        // 큐에서 기다리는 동안 같은 상품의 앞 작업이 요약을 저장했을 수 있어서 실행할 때 다시 본다
        if (!ReviewSummaryServiceImpl.needsSummary(reviewCount, mapper.selectByProductId(productId))) {
            return false;
        }
        String productName = mapper.selectProductName(productId);
        List<ReviewInputDto> reviews = mapper.selectRecentReviews(productId, MAX_INPUT_REVIEWS);
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                GeneratedSummaryDto summary = client.summarize(productName, reviews);
                save(productId, reviewCount, summary);
                failedAt.remove(productId);
                return true;
            } catch (ReviewSummaryException e) {
                log.warn("후기 요약 생성 실패 ({}/{}): productId={}, 사유={}",
                        attempt, MAX_ATTEMPTS, productId, e.getMessage());
            }
        }
        failedAt.put(productId, Instant.now());
        return false;
    }

    private void save(long productId, int reviewCount, GeneratedSummaryDto summary) {
        ReviewSummaryRowDto row = new ReviewSummaryRowDto();
        row.setProductId(productId);
        row.setFeatures(summary.features());
        row.setRecommendedFor(summary.recommendedFor());
        row.setBasedOnCount(reviewCount);
        row.setModel(client.modelName());
        mapper.upsert(row);
    }
}
