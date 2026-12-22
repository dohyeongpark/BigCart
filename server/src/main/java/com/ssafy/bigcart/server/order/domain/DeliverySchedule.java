package com.ssafy.bigcart.server.order.domain;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.IntStream;

/**
 * 일반 주문의 희망 배송 날짜와 시간 규칙. 앱 주문서(CheckoutSchedule.kt)와 같은 규칙이다.
 * 날짜는 오늘부터 2주 후까지 요일 제한이 없고, 시간은 오전 11시부터 오후 8시까지 1시간 단위다.
 * 소분 방의 배송일은 SplitRoomSchedule 이 정한다.
 */
public final class DeliverySchedule {

    static final int RANGE_DAYS = 14;
    static final int FIRST_HOUR = 11;
    static final int LAST_HOUR = 20;

    /** 쇼퍼가 장을 볼 시간. 앱 CheckoutSchedule.kt 의 ORDER_LEAD_HOURS 와 같다. */
    static final Duration PREPARE_TIME = Duration.ofHours(3);

    private DeliverySchedule() {
    }

    /** 고를 수 있는 날짜. 오늘은 고를 시간이 남아 있을 때만 들어간다. */
    public static List<LocalDate> openDates(LocalDateTime now) {
        return now.toLocalDate().datesUntil(lastDate(now).plusDays(1))
                .filter(date -> !openTimes(date, now).isEmpty())
                .toList();
    }

    /** 그날 고를 수 있는 시간. 준비 시간이 모자란 이른 시간은 뺀다. */
    public static List<LocalTime> openTimes(LocalDate date, LocalDateTime now) {
        return IntStream.rangeClosed(FIRST_HOUR, LAST_HOUR)
                .mapToObj(hour -> LocalTime.of(hour, 0))
                .filter(time -> !isTooSoon(date, time, now))
                .toList();
    }

    /**
     * 2주 안의 날짜인지. 이미 지난 날짜도 true 다.
     * 화면을 열어 둔 사이 시간이 지난 고객에게 날짜 오류가 아니라 시간을 다시 고르라고(isTooSoon) 답하기 위해서다.
     */
    public static boolean isDeliveryDate(LocalDate date, LocalDateTime now) {
        return !date.isAfter(lastDate(now));
    }

    /** 오전 11시부터 오후 8시 사이의 정각인지. */
    public static boolean isDeliveryTime(LocalTime time) {
        return time.equals(LocalTime.of(time.getHour(), 0)) && time.getHour() >= FIRST_HOUR && time.getHour() <= LAST_HOUR;
    }

    /** 준비 시간보다 적게 남았는지. 정확히 3시간 남았으면 아직 고를 수 있다. */
    public static boolean isTooSoon(LocalDate date, LocalTime time, LocalDateTime now) {
        return date.atTime(time).isBefore(now.plus(PREPARE_TIME));
    }

    private static LocalDate lastDate(LocalDateTime now) {
        return now.toLocalDate().plusDays(RANGE_DAYS);
    }
}
