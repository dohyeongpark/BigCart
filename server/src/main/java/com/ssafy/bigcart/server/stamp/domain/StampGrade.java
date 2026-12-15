package com.ssafy.bigcart.server.stamp.domain;

import java.math.BigDecimal;

/**
 * Stamp 등급과 대행 수수료 할인율 (명세 F14 표의 제안값).
 * 누적 Stamp 가 minStamps 이상인 가장 높은 등급이 고객 등급이다.
 * TODO(명세 11장): 등급 구간·할인율이 확정되면 이 표만 고친다.
 */
public enum StampGrade {

    WELCOME(0, 0),
    SILVER(3, 10),
    GOLD(10, 20),
    VIP(20, 30);

    private final int minStamps;
    private final int discountPercent;

    StampGrade(int minStamps, int discountPercent) {
        this.minStamps = minStamps;
        this.discountPercent = discountPercent;
    }

    /** 누적 Stamp 수의 등급. 음수는 들어올 수 없다(users.stamp_count CHECK). */
    public static StampGrade of(int stampCount) {
        if (stampCount < 0) {
            throw new IllegalArgumentException("Stamp 수는 0 이상이어야 합니다: " + stampCount);
        }
        StampGrade grade = WELCOME;
        for (StampGrade g : values()) {
            if (stampCount >= g.minStamps) {
                grade = g;
            }
        }
        return grade;
    }

    public int discountPercent() {
        return discountPercent;
    }

    /** PriceCalculator 에 넘기는 할인율(예: 10% → 0.10). */
    public BigDecimal discountRate() {
        return BigDecimal.valueOf(discountPercent, 2);
    }

    /** 다음 등급까지 더 모아야 하는 Stamp 수. 가장 높은 등급이면 null. */
    public Integer stampsToNext(int stampCount) {
        int next = ordinal() + 1;
        return next < values().length ? values()[next].minStamps - stampCount : null;
    }
}
