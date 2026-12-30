package com.bigcart.server.review.service;

import com.bigcart.server.review.domain.SummaryCircuitBreaker;
import com.bigcart.server.review.mapper.ReviewSummaryMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 외부 AI 를 너무 많이 부르지 않게 지키는 곳. 세 가지를 본다.
 * <ul>
 *   <li>하루 총 호출 수 상한(bigcart.ai.daily-call-limit). 부르기 직전에 DB 에서 하나 센다. 재시도도 한 번으로 센다.
 *       날짜는 한국 날짜이고, 서버를 다시 띄워도 그날 센 수는 남는다.</li>
 *   <li>차단기: 상품을 가리지 않고 연달아 breaker-failures 번 실패하면 breaker-pause 동안 모두 멈춘다.
 *       서버 메모리에만 있어 다시 띄우면 풀리지만, 상품별 재시도 대기(review_summary_state)와 하루 상한은 DB 에 남는다.</li>
 *   <li>대기열에 들어갔거나 만드는 중인 상품. 같은 상품을 대기열에 여러 번 넣지 않는다.</li>
 * </ul>
 */
@Component
public class ReviewSummaryCallGuard {

    private static final Logger log = LoggerFactory.getLogger(ReviewSummaryCallGuard.class);

    private final ReviewSummaryMapper mapper;
    private final Clock clock;
    private final int dailyCallLimit;
    private final int breakerFailures;
    private final Duration breakerPause;
    private final Set<Long> queued = ConcurrentHashMap.newKeySet();
    private volatile SummaryCircuitBreaker breaker;
    /** 하루 상한에 닿은 날. 그날은 DB 를 다시 보지 않고 건너뛴다. */
    private volatile LocalDate exhaustedOn;

    public ReviewSummaryCallGuard(ReviewSummaryMapper mapper, Clock clock,
                                  @Value("${bigcart.ai.daily-call-limit:1000}") int dailyCallLimit,
                                  @Value("${bigcart.ai.breaker-failures:5}") int breakerFailures,
                                  @Value("${bigcart.ai.breaker-pause:PT30M}") Duration breakerPause) {
        this.mapper = mapper;
        this.clock = clock;
        this.dailyCallLimit = dailyCallLimit;
        this.breakerFailures = breakerFailures;
        this.breakerPause = breakerPause;
        this.breaker = new SummaryCircuitBreaker(breakerFailures, breakerPause);
    }

    /** 지금 요약을 만들어도 되는지(차단기가 닫혀 있고 오늘 상한이 남았는지). DB 는 읽지 않는다. */
    public boolean isOpenForCalls() {
        return !breaker.isOpen(clock.instant()) && !LocalDate.now(clock).equals(exhaustedOn);
    }

    /** 외부 호출 한 번을 오늘 몫에서 뗀다. 상한에 닿았으면 false 이고 부르면 안 된다. */
    public boolean tryReserveCall() {
        LocalDate today = LocalDate.now(clock);
        if (today.equals(exhaustedOn)) {
            return false;
        }
        mapper.ensureDailyCallRow(today);
        if (mapper.reserveDailyCall(today, dailyCallLimit) == 0) {
            exhaustedOn = today;
            log.warn("후기 요약: 오늘 외부 AI 호출 상한({}번)에 닿아 내일까지 요약을 만들지 않아요.", dailyCallLimit);
            return false;
        }
        return true;
    }

    public void recordSuccess() {
        breaker.recordSuccess();
    }

    public void recordFailure() {
        if (breaker.recordFailure(clock.instant())) {
            log.warn("후기 요약: 연달아 {}번 실패해 {} 동안 요약 생성을 멈춰요.", breakerFailures, breakerPause);
        }
    }

    /** 대기열에 넣기 전에 부른다. 이미 대기 중이거나 만드는 중인 상품이면 false. */
    public boolean enter(long productId) {
        return queued.add(productId);
    }

    /** 생성 작업이 끝났거나 대기열에 넣지 못했을 때 부른다. */
    public void leave(long productId) {
        queued.remove(productId);
    }

    /** 테스트가 차단기와 상한 기억을 처음 상태로 돌린다. */
    void reset() {
        breaker = new SummaryCircuitBreaker(breakerFailures, breakerPause);
        exhaustedOn = null;
        queued.clear();
    }
}
