package com.ssafy.bigcart.server.order.domain;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record DeliveryWindow(LocalDate date, DeliverySlot slot) {

    /** 쇼퍼가 장을 볼 시간. 앱 CheckoutSchedule.kt 의 ORDER_LEAD_HOURS 와 같다. 시작까지 이보다 적게 남은 시간대는 마감이다. */
    static final Duration PREPARE_TIME = Duration.ofHours(3);

    /** 앱과 같은 기준: 시작이 정확히 3시간 남았으면 아직 고를 수 있다. */
    public boolean isClosed(LocalDateTime now) {
        return date.atTime(slot.start()).isBefore(now.plus(PREPARE_TIME));
    }
}
