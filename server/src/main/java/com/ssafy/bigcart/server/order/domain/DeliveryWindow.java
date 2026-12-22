package com.ssafy.bigcart.server.order.domain;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record DeliveryWindow(LocalDate date, DeliverySlot slot) {

    /** 쇼퍼가 장을 볼 시간. 시작까지 이보다 적게 남은 시간대는 마감이다. */
    static final Duration PREPARE_TIME = Duration.ofHours(2);

    /** 앱과 같은 기준: 시작이 정확히 2시간 남았으면 아직 고를 수 있다. */
    public boolean isClosed(LocalDateTime now) {
        return date.atTime(slot.start()).isBefore(now.plus(PREPARE_TIME));
    }
}
