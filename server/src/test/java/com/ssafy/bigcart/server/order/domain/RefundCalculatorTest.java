package com.ssafy.bigcart.server.order.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class RefundCalculatorTest {

    private final RefundCalculator calculator = new RefundCalculator();

    @Test
    void 일부_품절이면_품절_품목_금액만_환불한다() {
        // 05_seed_order.sql 주문 #2: 승인 68,370, 계란 16,990 품절 → 최종 51,380
        RefundResult result = calculator.calculate(68370, List.of(
                new RefundItem(21990, 1, false),
                new RefundItem(19990, 1, false),
                new RefundItem(16990, 1, true)));

        assertThat(result.refundAmount()).isEqualTo(16990);
        assertThat(result.finalAmount()).isEqualTo(51380);
        assertThat(result.allSoldOut()).isFalse();
    }

    @Test
    void 전_품목_품절이면_수수료와_배송비까지_전액_환불한다() {
        RefundResult result = calculator.calculate(26590, List.of(
                new RefundItem(20990, 1, true), new RefundItem(1000, 2, true)));

        assertThat(result.refundAmount()).isEqualTo(26590);
        assertThat(result.finalAmount()).isZero();
        assertThat(result.allSoldOut()).isTrue();
    }

    @Test
    void 환불액이_승인_금액보다_크면_예외가_난다() {
        assertThatThrownBy(() -> calculator.calculate(1000, List.of(
                new RefundItem(5000, 1, true), new RefundItem(100, 1, false))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
