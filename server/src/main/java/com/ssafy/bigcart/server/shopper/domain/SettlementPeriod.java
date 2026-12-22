package com.ssafy.bigcart.server.shopper.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/** 정산 내역의 기간. 오늘(한국 날짜)이 들어 있는 하루, 월요일~일요일, 1일~말일이다. */
public enum SettlementPeriod {
    DAY, WEEK, MONTH;

    public LocalDate start(LocalDate today) {
        return switch (this) {
            case DAY -> today;
            case WEEK -> monday(today);
            case MONTH -> today.withDayOfMonth(1);
        };
    }

    public LocalDate end(LocalDate today) {
        return switch (this) {
            case DAY -> today;
            case WEEK -> monday(today).plusDays(6);
            case MONTH -> today.with(TemporalAdjusters.lastDayOfMonth());
        };
    }

    public static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
