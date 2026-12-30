package com.bigcart.server.review.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class ReviewWindowTest {

    static final ReviewWindow WINDOW = new ReviewWindow(30, 90);
    /** 12월 1일 오후에 받았다. */
    static final LocalDateTime COMPLETED = LocalDateTime.of(2026, 12, 1, 14, 30);

    @Test
    void 쓰기는_완료일부터_30일째_되는_날까지_고치기는_90일째_되는_날까지다() {
        assertThat(WINDOW.writableUntil(COMPLETED)).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(WINDOW.editableUntil(COMPLETED)).isEqualTo(LocalDate.of(2027, 3, 1));
    }

    @Test
    void 마지막_날_23시_59분까지_쓸_수_있고_다음_날_0시부터_못_쓴다() {
        assertThat(WINDOW.canWrite(COMPLETED, LocalDateTime.of(2026, 12, 31, 23, 59, 59))).isTrue();
        assertThat(WINDOW.canWrite(COMPLETED, LocalDateTime.of(2027, 1, 1, 0, 0))).isFalse();
    }

    @Test
    void 마지막_날_23시_59분까지_고칠_수_있고_다음_날_0시부터_못_고친다() {
        assertThat(WINDOW.canEdit(COMPLETED, LocalDateTime.of(2027, 3, 1, 23, 59, 59))).isTrue();
        assertThat(WINDOW.canEdit(COMPLETED, LocalDateTime.of(2027, 3, 2, 0, 0))).isFalse();
    }

    @Test
    void 받은_시각이_아니라_받은_날짜로_센다() {
        // 0시 1분에 받았든 23시 59분에 받았든 마지막 날은 같다
        assertThat(WINDOW.writableUntil(LocalDateTime.of(2026, 12, 1, 0, 1)))
                .isEqualTo(WINDOW.writableUntil(LocalDateTime.of(2026, 12, 1, 23, 59)));
    }

    @Test
    void 받은_당일과_그_전_시각에도_열려_있다() {
        assertThat(WINDOW.canWrite(COMPLETED, COMPLETED)).isTrue();
        assertThat(ReviewWindow.isOpen(LocalDate.of(2026, 12, 31), LocalDateTime.of(2026, 12, 1, 0, 0))).isTrue();
    }

    @Test
    void 기한이_0일이면_받은_날에만_된다() {
        ReviewWindow sameDay = new ReviewWindow(0, 0);
        assertThat(sameDay.canWrite(COMPLETED, LocalDateTime.of(2026, 12, 1, 23, 59))).isTrue();
        assertThat(sameDay.canWrite(COMPLETED, LocalDateTime.of(2026, 12, 2, 0, 0))).isFalse();
    }

    @Test
    void 기한은_음수일_수_없다() {
        assertThatThrownBy(() -> new ReviewWindow(-1, 90)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReviewWindow(30, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
