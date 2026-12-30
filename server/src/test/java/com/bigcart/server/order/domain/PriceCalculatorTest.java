package com.bigcart.server.order.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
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
        // 05_seed_order.sql 주문 #1: 86,970 + 8,700 + 3,500 = 99,170
        PriceQuote quote = calculator.quote(
                List.of(new PriceItem(24990, 1), new PriceItem(39990, 1), new PriceItem(21990, 1)),
                BigDecimal.ZERO, 기본설정(false));

        assertThat(quote.itemAmount()).isEqualTo(86970);
        assertThat(quote.fee()).isEqualTo(8700);
        assertThat(quote.deliveryFee()).isEqualTo(3500);
        assertThat(quote.approvedAmount()).isEqualTo(99170);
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
    void 수수료는_등급_할인을_적용한_뒤_100원_단위로_올린다() {
        // 12,345 × 0.10 = 1,234.5 → 1,300
        assertThat(PriceCalculator.fee(12345, new BigDecimal("0.10"), BigDecimal.ZERO)).isEqualTo(1300);
        // 10,001 × 0.10 × (1 − 0.15) = 850.085 → 900. 먼저 올렸다면 1,100 × 0.85 = 935 → 1,000
        assertThat(PriceCalculator.fee(10001, new BigDecimal("0.10"), new BigDecimal("0.15"))).isEqualTo(900);
        // 12,000 × 0.10 = 1,200 은 이미 100원 단위라 그대로다
        assertThat(PriceCalculator.fee(12000, new BigDecimal("0.10"), BigDecimal.ZERO)).isEqualTo(1200);
    }

    @Test
    void 상품_금액이_천만_원을_넘으면_ORDER_AMOUNT_LIMIT_EXCEEDED_이고_문구에_한도가_있다() {
        // 131,900원 × 999개 × 17줄 = 약 22억 원. 전에는 int 가 넘쳐 500 이었다
        List<PriceItem> items = Collections.nCopies(17, new PriceItem(131900, 999));

        assertThatThrownBy(() -> calculator.quote(items, BigDecimal.ZERO, 기본설정(false)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ORDER_AMOUNT_LIMIT_EXCEEDED);
                    assertThat(e.getMessage()).contains("1,000만 원");
                });
    }

    @Test
    void 상품_금액이_딱_천만_원이면_받고_1원이라도_넘으면_거절한다() {
        assertThat(calculator.quote(List.of(new PriceItem(10_000_000, 1)), BigDecimal.ZERO, 기본설정(false)).itemAmount())
                .isEqualTo(10_000_000);
        assertThatThrownBy(() -> calculator.quote(
                List.of(new PriceItem(10_000_000, 1), new PriceItem(1, 1)), BigDecimal.ZERO, 기본설정(false)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ORDER_AMOUNT_LIMIT_EXCEEDED));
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
