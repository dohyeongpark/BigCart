package com.ssafy.bigcart.server.splitroom.domain;

/** 소분 개당 가격 = 묶음 가격 ÷ 낱개 수, 100원 단위로 올림. 올려서 남는 차액은 돌려주지 않는다. */
public final class SplitUnitPrice {

    private static final int ROUNDING_UNIT = 100;

    private SplitUnitPrice() {
    }

    public static int of(int bundlePrice, int bundleCount) {
        return Math.ceilDiv(bundlePrice, bundleCount * ROUNDING_UNIT) * ROUNDING_UNIT;
    }
}
