package com.bigcart.server.review.service;

import com.bigcart.server.review.client.ReviewSummaryClient;
import com.bigcart.server.review.client.ReviewSummaryException;
import com.bigcart.server.review.config.ReviewSummaryAsyncConfig;
import com.bigcart.server.review.domain.ReviewSummaryRule;
import com.bigcart.server.review.dto.GeneratedSummaryDto;
import com.bigcart.server.review.dto.ReviewInputDto;
import com.bigcart.server.review.dto.ReviewSummaryRowDto;
import com.bigcart.server.review.dto.ReviewSummaryStateRowDto;
import com.bigcart.server.review.mapper.ReviewSummaryMapper;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 후기 요약을 만들어 review_summary 에 저장한다. 상품 상세 응답과 다른 스레드에서 돈다.
 * 실패하면 1회 재시도하고, 그래도 실패하면 저장하지 않고 실패를 review_summary_state 에 적는다(카드 숨김 유지).
 * 그 상품은 10분 뒤에 다시 해 보고, 또 실패할 때마다 기다리는 시간을 두 배로 늘린다(최대 24시간).
 * 외부 호출 수는 {@link ReviewSummaryCallGuard} 가 하루 상한과 차단기로 묶는다.
 *
 * <p>이 클래스에는 @Transactional 을 붙이지 않는다. 외부 호출을 기다리는 동안 DB 연결을 쥐지 않기 위해서다.
 * 저장만 짧은 트랜잭션으로 묶는다.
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
    private final ReviewSummaryCallGuard guard;
    private final TransactionTemplate transaction;
    private final long minRegenerateSeconds;

    public ReviewSummaryGenerator(ReviewSummaryMapper mapper, ReviewSummaryClient client, ReviewSummaryCallGuard guard,
                                  PlatformTransactionManager transactionManager,
                                  @Value("${bigcart.ai.min-regenerate-interval:PT10M}") Duration minRegenerateInterval) {
        this.mapper = mapper;
        this.client = client;
        this.guard = guard;
        this.transaction = new TransactionTemplate(transactionManager);
        this.minRegenerateSeconds = minRegenerateInterval.toSeconds();
    }

    /** 대기열에서 꺼내 만든다. 부르는 쪽이 먼저 {@link ReviewSummaryCallGuard#enter} 로 자리를 잡고 부른다. */
    @Async(ReviewSummaryAsyncConfig.EXECUTOR)
    public void generate(long productId) {
        try {
            generateNow(productId);
        } finally {
            guard.leave(productId);
        }
    }

    /**
     * 지금 이 상품의 요약을 만들 차례인지. 상세 조회가 대기열에 넣기 전에 보고, 생성 작업이 시작할 때 다시 본다.
     * 키가 없거나, 차단기가 열렸거나, 오늘 상한에 닿았거나, 실패한 뒤 기다리는 중이거나,
     * 요약을 만든 지 얼마 안 됐으면(bigcart.ai.min-regenerate-interval) 만들지 않는다.
     */
    boolean isDue(int reviewCount, ReviewSummaryRowDto cached, ReviewSummaryStateRowDto state) {
        if (!client.isEnabled() || !guard.isOpenForCalls()) {
            return false;
        }
        if (state != null && state.isWaiting()) {
            return false;
        }
        if (cached != null && cached.getAgeSeconds() < minRegenerateSeconds) {
            return false;
        }
        return ReviewSummaryRule.needsSummary(reviewCount, cached == null ? null : cached.getBasedOnCount(),
                state == null ? 0 : state.getChangeSeq(), state == null ? 0 : state.getSummarizedSeq());
    }

    /** 지금 스레드에서 바로 만든다. 만들어 저장했으면 true, 건너뛰었거나 실패하면 false. */
    boolean generateNow(long productId) {
        // change_seq 를 후기보다 먼저 읽는다. 읽는 사이에 후기가 바뀌면 요약이 반영한 값이 작게 남아 다음에 다시 만든다.
        ReviewSummaryStateRowDto state = mapper.selectState(productId);
        int reviewCount = mapper.countReviews(productId);
        // 대기열에서 기다리는 동안 앞 작업이 요약을 저장했거나 실패를 적었을 수 있어서 실행할 때 다시 본다
        if (!isDue(reviewCount, mapper.selectByProductId(productId), state)) {
            return false;
        }
        long changeSeq = state == null ? 0 : state.getChangeSeq();
        String productName = mapper.selectProductName(productId);
        List<ReviewInputDto> reviews = mapper.selectRecentReviews(productId, MAX_INPUT_REVIEWS);
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            if (!guard.tryReserveCall()) {
                // 오늘 몫이 없어 부르지 못했다. 실패로 세지 않는다.
                return false;
            }
            try {
                GeneratedSummaryDto summary = client.summarize(productName, reviews);
                save(productId, reviewCount, summary, changeSeq);
                guard.recordSuccess();
                return true;
            } catch (ReviewSummaryException e) {
                log.warn("후기 요약 생성 실패 ({}/{}): productId={}, 사유={}",
                        attempt, MAX_ATTEMPTS, productId, e.getMessage());
            } catch (RuntimeException e) {
                // 저장 단계의 오류(DB 등)도 실패로 센다. 세지 않으면 다음 조회 때 곧바로 다시 부른다.
                log.warn("후기 요약 저장 실패 ({}/{}): productId={}", attempt, MAX_ATTEMPTS, productId, e);
            }
        }
        recordFailure(productId, state);
        return false;
    }

    /** 요약과 "여기까지 반영했다"는 표시를 함께 저장한다. */
    private void save(long productId, int reviewCount, GeneratedSummaryDto summary, long changeSeq) {
        ReviewSummaryRowDto row = new ReviewSummaryRowDto();
        row.setProductId(productId);
        row.setFeatures(summary.features());
        row.setRecommendedFor(summary.recommendedFor());
        row.setBasedOnCount(reviewCount);
        row.setModel(client.modelName());
        transaction.executeWithoutResult(tx -> {
            mapper.upsert(row);
            mapper.markSummarized(productId, changeSeq);
        });
    }

    private void recordFailure(long productId, ReviewSummaryStateRowDto state) {
        int failCount = (state == null ? 0 : state.getFailCount()) + 1;
        guard.recordFailure();
        try {
            mapper.markFailed(productId, failCount, ReviewSummaryRule.retryDelay(failCount).toSeconds());
        } catch (RuntimeException e) {
            // 실패를 적지 못해도 차단기와 하루 상한이 호출 수를 묶는다.
            log.warn("후기 요약 실패 기록을 남기지 못했어요: productId={}", productId, e);
        }
    }
}
