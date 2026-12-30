package com.bigcart.server.review.report.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReviewRemovalNoticeTest {

    @Test
    void 상품_이름과_사유를_함께_적는다() {
        assertThat(ReviewRemovalNotice.body("신라면 120g x 30", "광고 글이에요"))
                .isEqualTo("신라면 120g x 30 후기 · 사유: 광고 글이에요");
    }

    @Test
    void 가장_긴_사유와_가장_긴_상품_이름이어도_사유는_그대로_두고_255자_안에_맞춘다() {
        String reason = "사".repeat(200);
        String body = ReviewRemovalNotice.body("상".repeat(100), reason);

        assertThat(body).hasSize(ReviewRemovalNotice.MAX_BODY_LENGTH).endsWith(" 후기 · 사유: " + reason);
        assertThat(body).startsWith("상상상").contains("…");
    }

    @Test
    void 상품_이름이_없어도_만든다() {
        assertThat(ReviewRemovalNotice.body(null, "욕설")).isEqualTo(" 후기 · 사유: 욕설");
    }
}
