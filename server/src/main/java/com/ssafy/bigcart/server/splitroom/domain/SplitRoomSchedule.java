package com.ssafy.bigcart.server.splitroom.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;

/** 소분 방의 날짜 규칙: 배송일과 모집 마감. */
public final class SplitRoomSchedule {

    static final DayOfWeek DELIVERY_DAY = DayOfWeek.SATURDAY;
    static final int MIN_DAYS_TO_DELIVERY = 2;

    private SplitRoomSchedule() {
    }

    public static LocalDate deliveryDate(LocalDate createdOn) {
        return createdOn.plusDays(MIN_DAYS_TO_DELIVERY).with(TemporalAdjusters.nextOrSame(DELIVERY_DAY));
    }

    public static LocalDateTime closesAt(LocalDate deliveryDate) {
        return deliveryDate.atStartOfDay();
    }

    public static boolean isRecruiting(SplitRoomStatus status, LocalDateTime closesAt, LocalDateTime now) {
        return status == SplitRoomStatus.OPEN && now.isBefore(closesAt);
    }
}
