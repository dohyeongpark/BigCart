package com.ssafy.bigcart.server.order.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/**
 * 주문서 금액 계산 (명세서 5장 "금액 규칙"). DB·HTTP 없이 값만 받아 계산한다.
 *
 * <pre>
 * 상품 금액      = Σ(단가 × 수량)
 * 대행 수수료    = 상품 금액 × 수수료율 × (1 − 등급 할인율)
 * 배송비        = 문 앞 배송: 할증이면 surcharge_fee, 아니면 delivery_fee / 픽업: 0원 (할증 없음)
 * 결제 예정 금액 = 상품 금액 + 대행 수수료 + 배송비
 * </pre>
 *
 * 반올림 규칙: 금액은 원 단위 정수다. 대행 수수료는 BigDecimal 로 정확히 곱한 뒤
 * 원 미만을 버린다(RoundingMode.DOWN). 고객에게 불리하지 않은 쪽으로 정했다.
 * 예) 상품 금액 12,345원 × 0.10 = 1,234.5원 → 1,234원
 */
public class PriceCalculator {

    /**
     * 주문서 금액을 계산한다.
     *
     * @param items        주문 품목 (비어 있으면 안 된다)
     * @param receiveType 수령 방식
     * @param discountRate 등급별 수수료 할인율 (0 이상 1 이하, 지금은 0)
     * @param settings     주문 시점 금액 설정값
     * @throws IllegalArgumentException 품목이 없거나 할인율이 범위를 벗어날 때
     * @throws ArithmeticException      금액이 int 범위를 넘을 때
     */
    public PriceQuote quote(List<PriceItem> items, ReceiveType receiveType,
                            BigDecimal discountRate, PriceSettings settings) {
        Objects.requireNonNull(items, "items");
        Objects.requireNonNull(receiveType, "receiveType");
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
        int deliveryFee = deliveryFee(receiveType, settings);
        int approvedAmount = Math.addExact(Math.addExact(itemAmount, fee), deliveryFee);

        return new PriceQuote(itemAmount, fee, deliveryFee, approvedAmount,
                settings.feeRate(), discountRate, surchargeApplied(receiveType, settings));
    }

    /** 상품 금액 = Σ(단가 × 수량). */
    static int itemAmount(List<PriceItem> items) {
        int sum = 0;
        for (PriceItem item : items) {
            sum = Math.addExact(sum, item.amount());
        }
        return sum;
    }

    /** 대행 수수료 = 상품 금액 × 수수료율 × (1 − 할인율), 원 미만 버림. */
    static int fee(int itemAmount, BigDecimal feeRate, BigDecimal discountRate) {
        return BigDecimal.valueOf(itemAmount)
                .multiply(feeRate)
                .multiply(BigDecimal.ONE.subtract(discountRate))
                .setScale(0, RoundingMode.DOWN)
                .intValueExact();
    }

    /** 배송비. 문 앞 배송은 할증 여부에 따라 delivery_fee 또는 surcharge_fee, 픽업은 할증과 상관없이 0원이다. */
    static int deliveryFee(ReceiveType receiveType, PriceSettings settings) {
        return switch (receiveType) {
            case DELIVERY -> settings.appliedDeliveryFee();
            case PICKUP -> 0;
        };
    }

    /** 할증 적용 여부. 픽업은 배송비가 없으므로 할증도 적용하지 않는다. */
    static boolean surchargeApplied(ReceiveType receiveType, PriceSettings settings) {
        return receiveType == ReceiveType.DELIVERY && settings.surchargeOn();
    }
}
