package com.bigcart.server.review.report.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ReviewReportReasonTest {

    @ParameterizedTest
    @EnumSource(value = ReviewReportReason.class, names = "OTHER", mode = EnumSource.Mode.EXCLUDE)
    void 정해진_사유는_설명이_없어도_되고_빈_설명은_null_로_저장한다(ReviewReportReason reason) {
        assertThat(reason.detailToStore(null)).isNull();
        assertThat(reason.detailToStore("   ")).isNull();
        assertThat(reason.detailToStore("  같은 글을 여러 상품에 올렸어요 ")).isEqualTo("같은 글을 여러 상품에 올렸어요");
    }

    @Test
    void 기타는_설명이_꼭_있어야_한다() {
        assertThatThrownBy(() -> ReviewReportReason.OTHER.detailToStore(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReviewReportReason.OTHER.detailToStore(" \t "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(ReviewReportReason.OTHER.detailToStore("다른 상품 사진이에요")).isEqualTo("다른 상품 사진이에요");
    }

    @Test
    void 설명은_앞뒤_공백을_뗀_200자까지_받는다() {
        String max = "가".repeat(200);
        assertThat(ReviewReportReason.SPAM.detailToStore(" " + max + " ")).isEqualTo(max);
        assertThatThrownBy(() -> ReviewReportReason.SPAM.detailToStore(max + "나"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
