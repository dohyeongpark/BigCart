package com.bigcart.server.order.domain;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 주문서 금액 계산 (명세서 5장 "금액 규칙"). DB·HTTP 없이 값만 받아 계산한다.
 *
 * <pre>
 * 상품 금액      = Σ(단가 × 수량)
 * 대행 수수료    = 상품 금액 × 수수료율 × (1 − 등급 할인율)
 * 배송비        = 할증이면 surcharge_fee, 아니면 delivery_fee (수령 방식은 문 앞 배송 하나)
 * 결제 예정 금액 = 상품 금액 + 대행 수수료 + 배송비
 * </pre>
 *
 * 반올림 규칙: 금액은 원 단위 정수다. 대행 수수료는 BigDecimal 로 등급 할인까지 정확히 곱한 뒤
 * 100원 단위로 올린다(SCRUM-102).
 * 예) 상품 금액 12,345원 × 0.10 = 1,234.5원 → 1,300원
 */
public class PriceCalculator {

    /** 한 주문의 상품 금액 상한(원). 이 아래면 수수료·배송비를 더해도 int 를 넘지 않는다. */
    static final int MAX_ITEM_AMOUNT = 10_000_000;

    /**
     * 주문서 금액을 계산한다.
     *
     * @param items        주문 품목 (비어 있으면 안 된다)
     * @param discountRate 등급별 수수료 할인율 (0 이상 1 이하, 지금은 0)
     * @param settings     주문 시점 금액 설정값
     * @throws IllegalArgumentException 품목이 없거나 할인율이 범위를 벗어날 때
     * @throws BusinessException        상품 금액이 MAX_ITEM_AMOUNT 를 넘을 때 (ORDER_AMOUNT_LIMIT_EXCEEDED)
     */
    public PriceQuote quote(List<PriceItem> items, BigDecimal discountRate, PriceSettings settings) {
        Objects.requireNonNull(items, "items");
        Objects.requireNonNull(discountRate, "discountRate");
        Objects.requireNonNull(settings, "settings");
        if (items.isEmpty()) {
            throw new IllegalArgumentException("주문 품목이 없습니다");
        }
        if (discountRate.signum() < 0 || discountRate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("할인율은 0 이상 1 이하여야 합니다: " + discountRate);
        }

        int itemAmount = itemAmount(items);
        int fee = fee(itemAmount, settings.feeRate(), discountRate);
        int deliveryFee = settings.appliedDeliveryFee();
        int approvedAmount = Math.addExact(Math.addExact(itemAmount, fee), deliveryFee);

        return new PriceQuote(itemAmount, fee, deliveryFee, approvedAmount,
                settings.feeRate(), discountRate, settings.surchargeOn());
    }

    /** 상품 금액 = Σ(단가 × 수량). long 으로 더해 상한을 넘으면 ORDER_AMOUNT_LIMIT_EXCEEDED(문구에 상한을 넣는다). */
    static int itemAmount(List<PriceItem> items) {
        long sum = 0;
        for (PriceItem item : items) {
            sum += (long) item.unitPrice() * item.quantity();
        }
        if (sum > MAX_ITEM_AMOUNT) {
            // 서버의 기본 로캘과 상관없이 "1,000" 으로 쓴다.
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_LIMIT_EXCEEDED, String.format(
                    Locale.KOREA, "한 번에 주문할 수 있는 상품 금액은 %,d만 원까지예요.", MAX_ITEM_AMOUNT / 10_000));
        }
        return (int) sum;
    }

    /** 대행 수수료 = 상품 금액 × 수수료율 × (1 − 할인율), 100원 단위로 올림. */
    static int fee(int itemAmount, BigDecimal feeRate, BigDecimal discountRate) {
        return BigDecimal.valueOf(itemAmount)
                .multiply(feeRate)
                .multiply(BigDecimal.ONE.subtract(discountRate))
                .setScale(-2, RoundingMode.UP)
                .intValueExact();
    }
}
