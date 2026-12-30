package com.bigcart.server.review.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReviewContentTest {

    @Test
    void 윈도우_줄바꿈을_맞추고_줄_끝_공백과_앞뒤_빈_줄을_지운다() {
        assertThat(ReviewContent.normalize("\n\n  첫 줄  \r\n둘째 줄\t \n\n"))
                .isEqualTo("첫 줄\n둘째 줄");
    }

    @Test
    void 이어진_빈_줄은_하나만_남긴다() {
        assertThat(ReviewContent.normalize("문단 하나\n\n\n\n문단 둘\n \n\u3000\n문단 셋"))
                .isEqualTo("문단 하나\n\n문단 둘\n\n문단 셋");
    }

    @Test
    void 줄_안의_들여쓰기와_공백은_그대로_둔다() {
        assertThat(ReviewContent.normalize("장점\n  - 양이 많다\n  - 값이  싸다"))
                .isEqualTo("장점\n  - 양이 많다\n  - 값이  싸다");
    }

    @Test
    void 빈_줄_수백_개로_밀어내는_글은_한_줄_띄운_두_줄이_된다() {
        String normalized = ReviewContent.normalize("가" + "\n".repeat(900) + "나");
        assertThat(normalized).isEqualTo("가\n\n나");
        assertThat(ReviewContent.lineCount(normalized)).isEqualTo(3);
        assertThat(ReviewContent.exceedsLineLimit(normalized)).isFalse();
    }

    @Test
    void 정리한_뒤_20줄까지_되고_21줄은_넘는다() {
        String twenty = "줄\n".repeat(19) + "줄";
        assertThat(ReviewContent.lineCount(twenty)).isEqualTo(ReviewContent.MAX_LINES);
        assertThat(ReviewContent.exceedsLineLimit(ReviewContent.normalize(twenty))).isFalse();
        assertThat(ReviewContent.exceedsLineLimit(ReviewContent.normalize(twenty + "\n줄"))).isTrue();
    }

    @Test
    void 빈_줄도_한_줄로_센다() {
        // 글 11줄 사이에 빈 줄 10개 = 21줄
        String spaced = "줄\n\n".repeat(10) + "줄";
        assertThat(ReviewContent.lineCount(ReviewContent.normalize(spaced))).isEqualTo(21);
    }
}
