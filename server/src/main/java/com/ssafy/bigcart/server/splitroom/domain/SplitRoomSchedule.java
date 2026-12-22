package com.ssafy.bigcart.server.splitroom.domain;

import com.ssafy.bigcart.server.order.domain.OrderCancelReason;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Optional;

/** 소분 방의 날짜 규칙: 배송일, 모집 마감, 자동 취소 시각. */
public final class SplitRoomSchedule {

    static final DayOfWeek DELIVERY_DAY = DayOfWeek.SATURDAY;
    static final int MIN_DAYS_TO_DELIVERY = 2;

    /** 다 찬 방은 고객이 취소할 수 없어서, 배송일 이 시각까지 쇼퍼가 없으면 서버가 취소한다. */
    static final LocalTime SHOPPER_DEADLINE = LocalTime.NOON;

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

    /**
     * 지금 자동 취소할 이유. 아직 취소할 때가 아니면 비어 있다.
     * NO_SHOPPER 는 시각만 본 결과다. 쇼퍼가 수락했는지는 주문 상태를 아는 쪽이 따로 확인한다.
     */
    public static Optional<OrderCancelReason> autoCancelReason(SplitRoomStatus status, LocalDateTime closesAt,
                                                               LocalDate deliveryDate, LocalDateTime now) {
        return switch (status) {
            case OPEN -> now.isBefore(closesAt) ? Optional.empty() : Optional.of(OrderCancelReason.ROOM_NOT_FILLED);
            case FULL -> now.isBefore(deliveryDate.atTime(SHOPPER_DEADLINE))
                    ? Optional.empty() : Optional.of(OrderCancelReason.NO_SHOPPER);
            case CANCELED -> Optional.empty();
        };
    }
}
