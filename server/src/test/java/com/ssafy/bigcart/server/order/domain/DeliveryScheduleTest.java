package com.ssafy.bigcart.server.order.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** 날짜 예시는 앱의 CheckoutCalendarTest 와 같다. */
class DeliveryScheduleTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    static final LocalDate LAST = LocalDate.of(2027, 1, 5);

    @Test
    void 시간대는_시작_3시간_전까지_고를_수_있다() {
        DeliveryWindow window = new DeliveryWindow(TODAY, DeliverySlot.FROM_14);

        assertThat(window.isClosed(TODAY.atTime(11, 0))).isFalse();
        assertThat(window.isClosed(TODAY.atTime(11, 0, 1))).isTrue();
        assertThat(window.isClosed(TODAY.minusDays(1).atTime(23, 59))).isFalse();
    }

    @Test
    void 오늘부터_2주_후까지_요일과_상관없이_모두_고를_수_있다() {
        assertThat(DeliverySchedule.openDates(TODAY.atTime(10, 0)))
                .hasSize(15)
                .containsExactlyElementsOf(TODAY.datesUntil(LAST.plusDays(1)).toList());
    }

    @Test
    void 오늘은_마지막_시간대가_마감되면_날짜에서_빠진다() {
        // 마지막 시간대는 18시에 시작하므로 15시까지 고를 수 있다
        assertThat(DeliverySchedule.openDates(TODAY.atTime(15, 0))).startsWith(TODAY).endsWith(LAST);
        assertThat(DeliverySchedule.openDates(TODAY.atTime(15, 1))).startsWith(TODAY.plusDays(1)).endsWith(LAST);
    }

    @Test
    void 배송_날짜는_2주_후까지이고_시간대가_모두_마감된_오늘과_지난_날짜도_맞다() {
        LocalDateTime allClosed = TODAY.atTime(15, 1);

        assertThat(DeliverySchedule.isDeliveryDate(TODAY, allClosed)).isTrue();
        assertThat(DeliverySchedule.isDeliveryDate(TODAY.minusDays(1), allClosed)).isTrue();
        assertThat(DeliverySchedule.isDeliveryDate(LAST, allClosed)).isTrue();
        assertThat(DeliverySchedule.isDeliveryDate(LAST.plusDays(1), allClosed)).isFalse();
    }

    @Test
    void 시간대_id_로_찾고_모르는_id_는_비어_있다() {
        assertThat(DeliverySlot.find("16-18")).hasValueSatisfying(slot -> {
            assertThat(slot.start()).hasToString("16:00");
            assertThat(slot.end()).hasToString("18:00");
        });
        assertThat(DeliverySlot.find("10-12")).isEmpty();
        assertThat(DeliverySlot.find(null)).isEmpty();
    }
}
