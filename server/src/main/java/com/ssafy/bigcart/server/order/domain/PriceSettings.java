package com.ssafy.bigcart.server.order.domain;

import com.ssafy.bigcart.server.setting.SettingKey;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;

/**
 * 금액 계산에 쓰는 서버 설정값 (app_setting). 코드에 고정하지 않고 주문 시점에 읽어서 넘긴다.
 *
 * @param feeRate      대행 수수료율 (fee_rate, 예: 0.10)
 * @param deliveryFee  기본 배송비 (delivery_fee, 예: 3500)
 * @param surchargeFee 할증 배송비 (surcharge_fee, 예: 4500)
 * @param surchargeOn  할증 적용 여부 (surcharge_on)
 */
public record PriceSettings(BigDecimal feeRate, int deliveryFee, int surchargeFee, boolean surchargeOn) {

    public PriceSettings {
        Objects.requireNonNull(feeRate, "feeRate");
        if (feeRate.signum() < 0 || feeRate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("수수료율은 0 이상 1 이하여야 합니다: " + feeRate);
        }
        if (deliveryFee < 0 || surchargeFee < 0) {
            throw new IllegalArgumentException("배송비는 0 이상이어야 합니다");
        }
    }

    /** app_setting 의 키-값 맵에서 만든다. 키 이름은 SettingKey 를 따른다. 키가 없거나 형식이 틀리면 IllegalArgumentException. */
    public static PriceSettings from(Map<String, String> settings) {
        try {
            return new PriceSettings(
                    new BigDecimal(require(settings, SettingKey.FEE_RATE).trim()),
                    Integer.parseInt(require(settings, SettingKey.DELIVERY_FEE).trim()),
                    Integer.parseInt(require(settings, SettingKey.SURCHARGE_FEE).trim()),
                    Boolean.parseBoolean(require(settings, SettingKey.SURCHARGE_ON).trim()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("금액 설정값 형식이 잘못됐습니다", e);
        }
    }

    /** 할증 여부에 따라 실제로 받을 배송비. */
    public int appliedDeliveryFee() {
        return surchargeOn ? surchargeFee : deliveryFee;
    }

    private static String require(Map<String, String> settings, String key) {
        String value = settings.get(key);
        if (value == null) {
            throw new IllegalArgumentException("금액 설정값이 없습니다: " + key);
        }
        return value;
    }
}
