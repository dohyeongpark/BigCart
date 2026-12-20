package com.ssafy.bigcart.server.order.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class DeliveryRangeCheckerTest {

    private final DeliveryRangeChecker checker = new DeliveryRangeChecker();

    /** 코스트코 대구점 (02_seed_base.sql) */
    private static final double 대구점_위도 = 35.9063700;
    private static final double 대구점_경도 = 128.6180920;

    /** 같은 경도에서 북쪽으로 km 만큼 떨어진 위도. 하버사인 거리와 정확히 맞도록 지구 반지름으로 계산한다. */
    private static double 북쪽으로(double lat, double km) {
        return lat + Math.toDegrees(km / DeliveryRangeChecker.EARTH_RADIUS_KM);
    }

    @Test
    void 반경과_딱_같은_20km면_배송_가능하다() {
        DeliveryAvailability result = checker.check(대구점_위도, 대구점_경도, 20,
                북쪽으로(대구점_위도, 20.0), 대구점_경도);

        assertThat(result.distanceKm()).isCloseTo(20.0, within(1e-9));
        assertThat(result.available()).isTrue();
    }

    @Test
    void 반경_20km를_조금이라도_넘으면_배송_불가와_사유를_돌려준다() {
        DeliveryAvailability result = checker.check(대구점_위도, 대구점_경도, 20,
                북쪽으로(대구점_위도, 20.01), 대구점_경도);

        assertThat(result.available()).isFalse();
        assertThat(result.reason()).contains("20km", "20.0km");
    }
}
