package com.bigcart.server.review.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class ReviewSummaryRuleTest {

    @Test
    void 후기가_5개_미만이면_만들지_않는다() {
        assertThat(ReviewSummaryRule.needsSummary(4, null, 0, 0)).isFalse();
        assertThat(ReviewSummaryRule.needsSummary(4, 9, 3, 0)).isFalse();
    }

    @Test
    void 요약이_없으면_만든다() {
        assertThat(ReviewSummaryRule.needsSummary(5, null, 0, 0)).isTrue();
    }

    @Test
    void 요약_뒤로_후기가_5개_이상_늘어야_다시_만든다() {
        assertThat(ReviewSummaryRule.needsSummary(14, 10, 0, 0)).isFalse();
        assertThat(ReviewSummaryRule.needsSummary(15, 10, 0, 0)).isTrue();
    }

    @Test
    void 후기_수가_요약_때보다_줄면_다시_만든다() {
        assertThat(ReviewSummaryRule.needsSummary(9, 10, 0, 0)).isTrue();
        assertThat(ReviewSummaryRule.needsSummary(10, 10, 0, 0)).isFalse();
    }

    @Test
    void 요약_뒤에_후기가_고쳐지거나_지워졌으면_다시_만든다() {
        assertThat(ReviewSummaryRule.needsSummary(10, 10, 3, 2)).isTrue();
        assertThat(ReviewSummaryRule.needsSummary(10, 10, 3, 3)).isFalse();
    }

    @Test
    void 재시도_간격은_10분에서_시작해_두_배씩_늘고_24시간을_넘지_않는다() {
        assertThat(ReviewSummaryRule.retryDelay(1)).isEqualTo(Duration.ofMinutes(10));
        assertThat(ReviewSummaryRule.retryDelay(2)).isEqualTo(Duration.ofMinutes(20));
        assertThat(ReviewSummaryRule.retryDelay(3)).isEqualTo(Duration.ofMinutes(40));
        assertThat(ReviewSummaryRule.retryDelay(8)).isEqualTo(Duration.ofMinutes(1280));
        assertThat(ReviewSummaryRule.retryDelay(9)).isEqualTo(Duration.ofHours(24));
        assertThat(ReviewSummaryRule.retryDelay(1000)).isEqualTo(Duration.ofHours(24));
        assertThat(ReviewSummaryRule.retryDelay(0)).isEqualTo(Duration.ofMinutes(10));
    }
}
