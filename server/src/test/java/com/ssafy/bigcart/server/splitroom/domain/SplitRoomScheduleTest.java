package com.ssafy.bigcart.server.splitroom.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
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
}
