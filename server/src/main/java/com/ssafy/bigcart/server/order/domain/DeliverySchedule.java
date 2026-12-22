package com.ssafy.bigcart.server.order.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

/**
 * 일반 주문의 배송 날짜 규칙: 오늘부터 2주 후까지 요일 제한 없이 고를 수 있다. 앱 주문서(CheckoutSchedule.kt)와 같은 규칙이다.
 * 소분 방의 배송일은 SplitRoomSchedule 이 정한다.
 */
public final class DeliverySchedule {

    static final int RANGE_DAYS = 14;

    private DeliverySchedule() {
    }

    /** 고를 수 있는 날짜. 오늘은 마감되지 않은 시간대가 남아 있을 때만 들어간다. */
    public static List<LocalDate> openDates(LocalDateTime now) {
        return now.toLocalDate().datesUntil(lastDate(now).plusDays(1))
                .filter(date -> hasOpenSlot(date, now))
                .toList();
    }

    /**
     * 2주 안의 날짜인지. 이미 지난 날짜도 true 다.
     * 화면을 열어 둔 사이 시간이 지난 고객에게 날짜 오류가 아니라 시간대 마감(DeliveryWindow.isClosed)으로 답하기 위해서다.
     */
    public static boolean isDeliveryDate(LocalDate date, LocalDateTime now) {
        return !date.isAfter(lastDate(now));
    }

    private static LocalDate lastDate(LocalDateTime now) {
        return now.toLocalDate().plusDays(RANGE_DAYS);
    }

    private static boolean hasOpenSlot(LocalDate date, LocalDateTime now) {
        return Arrays.stream(DeliverySlot.values()).anyMatch(slot -> !new DeliveryWindow(date, slot).isClosed(now));
    }
}
