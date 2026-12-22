package com.ssafy.bigcart.server.splitroom.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.order.domain.OrderCancelReason;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 2026-12-26 과 2027-01-02 는 토요일이다. */
class SplitRoomScheduleTest {

    static final LocalDate SATURDAY = LocalDate.of(2026, 12, 26);
    static final LocalDateTime CLOSES_AT = SATURDAY.atStartOfDay();

    @ParameterizedTest(name = "{0} 에 만들면 {1} 배송")
    @CsvSource({
            "2026-12-20, 2026-12-26", // 일
            "2026-12-24, 2026-12-26", // 목
            "2026-12-25, 2027-01-02", // 금
            "2026-12-26, 2027-01-02", // 토
            "2026-12-27, 2027-01-02"})
    void 배송일은_만든_날의_2일_뒤부터_처음_오는_토요일이다(LocalDate createdOn, LocalDate deliveryDate) {
        assertThat(SplitRoomSchedule.deliveryDate(createdOn)).isEqualTo(deliveryDate);
    }

    @Test
    void 모집은_배송일_0시에_끝난다() {
        assertThat(SplitRoomSchedule.closesAt(SATURDAY)).isEqualTo(LocalDateTime.of(2026, 12, 26, 0, 0));

        LocalDateTime lastSecond = CLOSES_AT.minusSeconds(1);
        assertThat(SplitRoomSchedule.isRecruiting(SplitRoomStatus.OPEN, CLOSES_AT, lastSecond)).isTrue();
        assertThat(SplitRoomSchedule.isRecruiting(SplitRoomStatus.OPEN, CLOSES_AT, CLOSES_AT)).isFalse();
        assertThat(SplitRoomSchedule.isRecruiting(SplitRoomStatus.FULL, CLOSES_AT, lastSecond)).isFalse();
        assertThat(SplitRoomSchedule.isRecruiting(SplitRoomStatus.CANCELED, CLOSES_AT, lastSecond)).isFalse();
    }

    @Test
    void 안_찬_방은_모집_마감에_다_찬_방은_배송일_낮_12시에_자동_취소할_때가_된다() {
        assertThat(reasonAt(SplitRoomStatus.OPEN, CLOSES_AT.minusSeconds(1))).isEmpty();
        assertThat(reasonAt(SplitRoomStatus.OPEN, CLOSES_AT)).contains(OrderCancelReason.ROOM_NOT_FILLED);

        assertThat(reasonAt(SplitRoomStatus.FULL, SATURDAY.atTime(11, 59, 59))).isEmpty();
        assertThat(reasonAt(SplitRoomStatus.FULL, SATURDAY.atTime(12, 0))).contains(OrderCancelReason.NO_SHOPPER);

        assertThat(reasonAt(SplitRoomStatus.CANCELED, SATURDAY.plusDays(1).atStartOfDay())).isEmpty();
    }

    private static Optional<OrderCancelReason> reasonAt(SplitRoomStatus status, LocalDateTime now) {
        return SplitRoomSchedule.autoCancelReason(status, CLOSES_AT, SATURDAY, now);
    }
}
