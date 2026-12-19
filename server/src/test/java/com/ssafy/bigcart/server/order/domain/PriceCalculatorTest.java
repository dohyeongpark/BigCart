package com.ssafy.bigcart.server.order.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PriceCalculatorTest {

    private final PriceCalculator calculator = new PriceCalculator();

    /** 02_seed_base.sql 과 같은 기본 설정 (수수료 10%, 배송비 3,500, 할증 4,500). */
    private static PriceSettings 기본설정(boolean surchargeOn) {
        return new PriceSettings(new BigDecimal("0.10"), 3500, 4500, surchargeOn);
    }

    @Test
    void 시드_주문_1번과_금액이_같다() {
        // 05_seed_order.sql 주문 #1: 86,970 + 8,697 + 3,500 = 99,167
        PriceQuote quote = calculator.quote(
                List.of(new PriceItem(24990, 1), new PriceItem(39990, 1), new PriceItem(21990, 1)),
                BigDecimal.ZERO, 기본설정(false));

        assertThat(quote.itemAmount()).isEqualTo(86970);
        assertThat(quote.fee()).isEqualTo(8697);
        assertThat(quote.deliveryFee()).isEqualTo(3500);
        assertThat(quote.approvedAmount()).isEqualTo(99167);
    }

    @Test
    void 할증이면_배송비는_4500원이다() {
        PriceQuote quote = calculator.quote(List.of(new PriceItem(10000, 1)),
                BigDecimal.ZERO, 기본설정(true));

        assertThat(quote.deliveryFee()).isEqualTo(4500);
        assertThat(quote.surchargeApplied()).isTrue();
        assertThat(quote.approvedAmount()).isEqualTo(10000 + 1000 + 4500);
    }

    @Test
    void 수수료의_원_미만은_버린다() {
        // 12,345 × 0.10 = 1,234.5 → 1,234
        assertThat(PriceCalculator.fee(12345, new BigDecimal("0.10"), BigDecimal.ZERO)).isEqualTo(1234);
        // 10,001 × 0.10 × (1 − 0.15) = 850.085 → 850
        assertThat(PriceCalculator.fee(10001, new BigDecimal("0.10"), new BigDecimal("0.15"))).isEqualTo(850);
    }

    @Test
    void 상품_금액이_천만_원을_넘으면_INVALID_INPUT_이다() {
        // 131,900원 × 999개 × 17줄 = 약 22억 원. 전에는 int 가 넘쳐 500 이었다
        List<PriceItem> items = Collections.nCopies(17, new PriceItem(131900, 999));

        assertThatThrownBy(() -> calculator.quote(items, BigDecimal.ZERO, 기본설정(false)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    @Test
    void 설정값이_빠졌거나_형식이_틀리면_예외가_난다() {
        assertThatThrownBy(() -> PriceSettings.from(Map.of("fee_rate", "0.10")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("delivery_fee");
        assertThatThrownBy(() -> PriceSettings.from(Map.of(
                "fee_rate", "십퍼센트", "delivery_fee", "3500", "surcharge_fee", "4500", "surcharge_on", "false")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
