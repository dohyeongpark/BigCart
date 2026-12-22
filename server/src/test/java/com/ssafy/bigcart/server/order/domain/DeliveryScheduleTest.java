package com.ssafy.bigcart.server.order.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 날짜 예시는 앱의 CheckoutCalendarTest 와 같다. */
class DeliveryScheduleTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    static final LocalDate LAST = LocalDate.of(2027, 1, 5);

    @Test
    void 내일은_오전_11시부터_오후_8시까지_1시간_단위로_고른다() {
        assertThat(DeliverySchedule.openTimes(TODAY.plusDays(1), TODAY.atTime(20, 0))).hasSize(10)
                .startsWith(LocalTime.of(11, 0), LocalTime.of(12, 0)).endsWith(LocalTime.of(20, 0));
    }

    @Test
    void 오늘은_3시간_뒤부터_고를_수_있다() {
        assertThat(DeliverySchedule.openTimes(TODAY, TODAY.atTime(8, 0))).startsWith(LocalTime.of(11, 0));
        assertThat(DeliverySchedule.openTimes(TODAY, TODAY.atTime(8, 0, 1))).startsWith(LocalTime.of(12, 0));
        assertThat(DeliverySchedule.openTimes(TODAY, TODAY.atTime(17, 0))).containsExactly(LocalTime.of(20, 0));
        assertThat(DeliverySchedule.openTimes(TODAY, TODAY.atTime(17, 0, 1))).isEmpty();
    }

    @Test
    void 오늘부터_2주_후까지_요일과_상관없이_모두_고를_수_있다() {
        assertThat(DeliverySchedule.openDates(TODAY.atTime(10, 0)))
                .hasSize(15)
                .containsExactlyElementsOf(TODAY.datesUntil(LAST.plusDays(1)).toList());
    }

    @Test
    void 오늘은_고를_시간이_없으면_날짜에서_빠진다() {
        assertThat(DeliverySchedule.openDates(TODAY.atTime(17, 0))).startsWith(TODAY).endsWith(LAST);
        assertThat(DeliverySchedule.openDates(TODAY.atTime(17, 1))).startsWith(TODAY.plusDays(1)).endsWith(LAST);
    }

    @Test
    void 배송_날짜는_2주_후까지이고_고를_시간이_없는_오늘과_지난_날짜도_맞다() {
        LocalDateTime evening = TODAY.atTime(17, 1);

        assertThat(DeliverySchedule.isDeliveryDate(TODAY, evening)).isTrue();
        assertThat(DeliverySchedule.isDeliveryDate(TODAY.minusDays(1), evening)).isTrue();
        assertThat(DeliverySchedule.isDeliveryDate(LAST, evening)).isTrue();
        assertThat(DeliverySchedule.isDeliveryDate(LAST.plusDays(1), evening)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"11:00", "14:00", "20:00"})
    void 오전_11시부터_오후_8시까지의_정각은_배송_시간이다(LocalTime time) {
        assertThat(DeliverySchedule.isDeliveryTime(time)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"00:00", "10:00", "10:59", "14:30", "14:00:01", "20:01", "21:00"})
    void 범위_밖이거나_정각이_아니면_배송_시간이_아니다(LocalTime time) {
        assertThat(DeliverySchedule.isDeliveryTime(time)).isFalse();
    }
}
