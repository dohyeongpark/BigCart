package com.ssafy.bigcart.server.splitroom.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SplitUnitPriceTest {

    @ParameterizedTest(name = "{0}원 ÷ {1}개 = 개당 {2}원")
    @CsvSource({
            // 833원 → 900원
            "24990, 30, 900",
            // 나누어떨어지고 100원 단위면 그대로
            "30000, 30, 1000",
            // 1,000.17원 → 1,100원. 원 미만을 먼저 버리면 1,000원이 된다
            "6001, 6, 1100",
            "50, 2, 100"})
    void 개당_가격은_100원_단위로_올린다(int bundlePrice, int bundleCount, int expected) {
        assertThat(SplitUnitPrice.of(bundlePrice, bundleCount)).isEqualTo(expected);
    }
}
