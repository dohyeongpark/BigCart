package com.bigcart.server.review.domain;

import java.time.Duration;

/**
 * A02 후기 요약을 언제 만들고 실패하면 언제 다시 해 보는지. 상세 조회(대기열에 넣을지)와 생성 작업(실행할 때 다시 확인)이 같이 쓴다.
 */
public final class ReviewSummaryRule {

    /** 이보다 후기가 적으면 요약하지 않고 보여 주지도 않는다(명세 A02: 한두 개 후기에 치우치지 않게). */
    public static final int MIN_REVIEWS = 5;
    /** 마지막 요약 뒤로 후기가 이만큼 늘면 다시 만든다. */
    public static final int REFRESH_STEP = 5;
    /** 처음 실패한 뒤 다시 해 보기까지의 시간. 연달아 실패할 때마다 두 배로 늘린다. */
    public static final Duration FIRST_RETRY_DELAY = Duration.ofMinutes(10);
    /** 재시도 간격의 상한. */
    public static final Duration MAX_RETRY_DELAY = Duration.ofHours(24);

    private ReviewSummaryRule() {
    }

    /**
     * 요약을 새로 만들어야 하는지. 후기가 {@value #MIN_REVIEWS}개 이상이고 아래 중 하나일 때다.
     * <ul>
     *   <li>요약이 없다</li>
     *   <li>요약을 만든 뒤 후기가 {@value #REFRESH_STEP}개 이상 늘었다</li>
     *   <li>후기 수가 요약을 만들 때보다 줄었다(지워졌다)</li>
     *   <li>요약을 만든 뒤 후기가 고쳐지거나 지워졌다(changeSeq 가 요약이 반영한 값보다 크다)</li>
     * </ul>
     *
     * @param basedOnCount  저장된 요약을 만들 때의 후기 수. 요약이 없으면 null
     * @param changeSeq     후기가 고쳐지거나 지워진 횟수
     * @param summarizedSeq 저장된 요약이 반영한 changeSeq
     */
    public static boolean needsSummary(int reviewCount, Integer basedOnCount, long changeSeq, long summarizedSeq) {
        if (reviewCount < MIN_REVIEWS) {
            return false;
        }
        if (basedOnCount == null) {
            return true;
        }
        return reviewCount - basedOnCount >= REFRESH_STEP
                || reviewCount < basedOnCount
                || changeSeq > summarizedSeq;
    }

    /** 연달아 failCount 번 실패한 상품을 다시 해 보기까지 기다릴 시간: 10분, 20분, 40분 … 최대 24시간. */
    public static Duration retryDelay(int failCount) {
        if (failCount <= 1) {
            return FIRST_RETRY_DELAY;
        }
        // 2^8 배(약 42시간)면 이미 상한을 넘으므로 그 위는 계산하지 않는다(넘침 방지).
        int doublings = Math.min(failCount - 1, 8);
        Duration delay = FIRST_RETRY_DELAY.multipliedBy(1L << doublings);
        return delay.compareTo(MAX_RETRY_DELAY) > 0 ? MAX_RETRY_DELAY : delay;
    }
}
