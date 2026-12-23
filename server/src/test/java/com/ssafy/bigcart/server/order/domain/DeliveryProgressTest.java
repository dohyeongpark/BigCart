package com.ssafy.bigcart.server.order.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.bigcart.server.order.domain.DeliveryProgress.Fix;
import com.ssafy.bigcart.server.order.domain.DeliveryProgress.Point;
import com.ssafy.bigcart.server.order.domain.DeliveryProgress.Result;
import com.ssafy.bigcart.server.order.domain.DeliveryProgress.Stop;
import java.util.List;
import org.junit.jupiter.api.Test;

class DeliveryProgressTest {

    /** 코스트코 대구점 (02_seed_base.sql) */
    private static final Point 매장 = new Point(35.9063700, 128.6180920);

    /** 매장에서 북쪽으로 km 만큼 떨어진 곳. 음수면 남쪽이다. */
    private static Point 북쪽(double km) {
        return new Point(매장.lat() + Math.toDegrees(km / DeliveryRangeChecker.EARTH_RADIUS_KM), 매장.lng());
    }

    private static Stop 배달_전(double km) {
        return new Stop(북쪽(km), null);
    }

    private static Stop 배달_완료(double km, long 지난_초) {
        return new Stop(북쪽(km), 지난_초);
    }

    private static Fix 위치(double km, long 지난_초) {
        return new Fix(북쪽(km), 지난_초);
    }

    // ---- 쇼퍼 위치를 받지 못했을 때: 시간으로 추정 ----

    @Test
    void 방금_출발했으면_0퍼센트다() {
        Result result = DeliveryProgress.of(매장, List.of(배달_전(10)), 0, null);

        assertThat(result.shopperPercent()).isZero();
        assertThat(result.estimated()).isTrue();
    }

    @Test
    void 시속_20km로_지난_시간만큼_가까워진다() {
        // 10km 길을 15분 동안 5km 왔다.
        assertThat(DeliveryProgress.of(매장, List.of(배달_전(10)), 15 * 60, null).shopperPercent()).isEqualTo(50);
    }

    @Test
    void 오래_지나도_배달_완료_전에는_구간의_90퍼센트에서_멈춘다() {
        assertThat(DeliveryProgress.of(매장, List.of(배달_전(10)), 24 * 3600, null).shopperPercent()).isEqualTo(90);
    }

    @Test
    void 지난_시간이_음수여도_0퍼센트다() {
        assertThat(DeliveryProgress.of(매장, List.of(배달_전(10)), -30, null).shopperPercent()).isZero();
    }

    @Test
    void 길은_매장에서_배송지를_차례로_이은_거리다() {
        // 앞 배송지는 북쪽 3km, 내 배송지는 남쪽 4km 라서 길은 3 + 7 = 10km 다. 앞 배송지를 방금 배달했으면 3km 지점이다.
        Result result = DeliveryProgress.of(매장, List.of(배달_완료(3, 0), 배달_전(-4)), 3600, null);

        assertThat(result.shopperPercent()).isEqualTo(30);
    }

    @Test
    void 앞_배송지를_배달하기_전에는_그_배송지를_넘어가지_않는다() {
        // 첫 구간 2km 의 90% = 1.8km → 18%
        Result result = DeliveryProgress.of(매장, List.of(배달_전(2), 배달_전(10)), 24 * 3600, null);

        assertThat(result.shopperPercent()).isEqualTo(18);
    }

    @Test
    void 앞_배송지를_배달하면_그곳에서_다시_출발한다() {
        // 2km 지점에서 배달을 마친 지 6분(2km) → 4km 지점
        Result result = DeliveryProgress.of(매장, List.of(배달_완료(2, 6 * 60), 배달_전(10)), 3600, null);

        assertThat(result.shopperPercent()).isEqualTo(40);
    }

    @Test
    void 앞_배송지_여러_곳_가운데_가장_뒤에서_배달한_곳을_기준으로_한다() {
        Result result = DeliveryProgress.of(매장,
                List.of(배달_완료(2, 3600), 배달_완료(5, 0), 배달_전(10)), 7200, null);

        assertThat(result.shopperPercent()).isEqualTo(50);
    }

    @Test
    void 거리가_거의_없는_이웃도_구간마다_최소_길이를_둔다() {
        // 구간이 모두 0.3km 로 잡혀 3등분된다. 한 곳을 방금 배달할 때마다 3분의 1씩 다가온다.
        assertThat(DeliveryProgress.of(매장, List.of(배달_완료(0, 0), 배달_전(0), 배달_전(0)), 3600, null)
                .shopperPercent()).isEqualTo(33);
        assertThat(DeliveryProgress.of(매장, List.of(배달_완료(0, 3600), 배달_완료(0, 0), 배달_전(0)), 7200, null)
                .shopperPercent()).isEqualTo(67);
    }

    @Test
    void 방금_배달한_앞_배송지가_내_바로_옆이어도_99퍼센트다() {
        // 100km 를 와서 남은 구간은 최소 길이 0.3km 뿐이다. 반올림하면 100 이지만 배달 완료 전에는 99 다.
        Result result = DeliveryProgress.of(매장, List.of(배달_완료(100, 0), 배달_전(100)), 3600, null);

        assertThat(result.shopperPercent()).isEqualTo(99);
    }

    @Test
    void 배송지가_없으면_예외다() {
        assertThatThrownBy(() -> DeliveryProgress.of(매장, List.of(), 0, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- 쇼퍼 위치를 받았을 때 ----

    @Test
    void 방금_받은_위치면_시간과_상관없이_그_위치다() {
        // 출발한 지 한 시간이 지났어도 쇼퍼는 3km 지점에 있다.
        Result result = DeliveryProgress.of(매장, List.of(배달_전(10)), 3600, 위치(3, 5));

        assertThat(result.shopperPercent()).isEqualTo(30);
        assertThat(result.estimated()).isFalse();
    }

    @Test
    void 방금_받은_위치는_추정과_달리_90퍼센트를_넘을_수_있다() {
        Result result = DeliveryProgress.of(매장, List.of(배달_전(10)), 3600, 위치(9.7, 5));

        assertThat(result.shopperPercent()).isEqualTo(97);
    }

    @Test
    void 문_앞에_있어도_배달_완료_전에는_99퍼센트다() {
        assertThat(DeliveryProgress.of(매장, List.of(배달_전(10)), 3600, 위치(10, 0)).shopperPercent()).isEqualTo(99);
    }

    @Test
    void 배송지에서_구간_길이보다_멀리_있으면_구간의_시작이다() {
        // 매장 반대쪽으로 5km 가 있다.
        assertThat(DeliveryProgress.of(매장, List.of(배달_전(10)), 600, 위치(-5, 5)).shopperPercent()).isZero();
    }

    @Test
    void 앞_배송지를_배달하기_전에는_그_배송지까지_남은_거리로_놓는다() {
        // 첫 배송지(2km)까지 0.5km 남았다 → 1.5km 지점
        Result result = DeliveryProgress.of(매장, List.of(배달_전(2), 배달_전(10)), 600, 위치(1.5, 5));

        assertThat(result.shopperPercent()).isEqualTo(15);
    }

    @Test
    void 앞_배송지를_배달한_뒤에는_다음_배송지까지_남은_거리로_놓는다() {
        Result result = DeliveryProgress.of(매장, List.of(배달_완료(2, 300), 배달_전(10)), 3600, 위치(6, 5));

        assertThat(result.shopperPercent()).isEqualTo(60);
        assertThat(result.estimated()).isFalse();
    }

    @Test
    void 방금_받은_위치는_앞_배송지_배달보다_먼저_받았어도_쓴다() {
        // 배달을 마친 직후라 다음 위치가 아직 오지 않았다. 쇼퍼는 그 배송지에 있다.
        Result result = DeliveryProgress.of(매장, List.of(배달_완료(2, 3), 배달_전(10)), 3600, 위치(2, 8));

        assertThat(result.shopperPercent()).isEqualTo(20);
        assertThat(result.estimated()).isFalse();
    }

    @Test
    void 위치가_1분_넘게_오지_않으면_마지막_위치에서_시간으로_추정한다() {
        // 3km 지점에서 6분(2km) 전에 마지막으로 받았다 → 5km 지점
        Result result = DeliveryProgress.of(매장, List.of(배달_전(10)), 3600, 위치(3, 6 * 60));

        assertThat(result.shopperPercent()).isEqualTo(50);
        assertThat(result.estimated()).isTrue();
    }

    @Test
    void 위치를_받은_지_딱_1분이면_아직_그_위치다() {
        Result result = DeliveryProgress.of(매장, List.of(배달_전(10)), 3600, 위치(3, 60));

        assertThat(result.shopperPercent()).isEqualTo(30);
        assertThat(result.estimated()).isFalse();
    }

    @Test
    void 마지막_위치가_이미_90퍼센트를_넘었으면_추정으로_더_가지_않는다() {
        Result result = DeliveryProgress.of(매장, List.of(배달_전(10)), 7200, 위치(9.5, 3600));

        assertThat(result.shopperPercent()).isEqualTo(95);
        assertThat(result.estimated()).isTrue();
    }

    @Test
    void 출발하기_전에_받은_오래된_위치는_쓰지_않는다() {
        // 앞선 배달 때 남은 위치다. 출발한 지 3분(1km)으로 추정한다.
        Result result = DeliveryProgress.of(매장, List.of(배달_전(10)), 3 * 60, 위치(8, 3600));

        assertThat(result.shopperPercent()).isEqualTo(10);
        assertThat(result.estimated()).isTrue();
    }

    @Test
    void 앞_배송지_배달보다_먼저_받은_오래된_위치는_쓰지_않는다() {
        // 2km 지점에서 배달을 마친 지 3분(1km) → 3km 지점
        Result result = DeliveryProgress.of(매장, List.of(배달_완료(2, 3 * 60), 배달_전(10)), 3600, 위치(1, 600));

        assertThat(result.shopperPercent()).isEqualTo(30);
    }
}
