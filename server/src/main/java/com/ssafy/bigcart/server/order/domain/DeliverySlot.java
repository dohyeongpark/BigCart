package com.ssafy.bigcart.server.order.domain;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.Optional;

/**
 * 배송 시간대. 앱 CheckoutSchedule.kt 의 세 시간대와 같다.
 * id 는 앱과 주고받고 orders.delivery_slot 에 저장하는 값이라, 바꾸면 ck_orders_delivery 도 같이 고친다.
 */
public enum DeliverySlot {
    FROM_14("14-16", 14),
    FROM_16("16-18", 16),
    FROM_18("18-20", 18);

    private static final int HOURS = 2;

    private final String id;
    private final LocalTime start;

    DeliverySlot(String id, int startHour) {
        this.id = id;
        this.start = LocalTime.of(startHour, 0);
    }

    public static Optional<DeliverySlot> find(String id) {
        return Arrays.stream(values()).filter(slot -> slot.id.equals(id)).findFirst();
    }

    public String id() {
        return id;
    }

    public LocalTime start() {
        return start;
    }

    public LocalTime end() {
        return start.plusHours(HOURS);
    }
}
