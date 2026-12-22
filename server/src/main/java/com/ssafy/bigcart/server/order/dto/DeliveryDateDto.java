package com.ssafy.bigcart.server.order.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 고를 수 있는 배송 날짜 하루와 그날 고를 수 있는 시간.
 *
 * @param times "HH:mm". 주문할 때 deliveryTime 으로 그대로 보낸다
 */
public record DeliveryDateDto(
        LocalDate date,
        @JsonFormat(pattern = "HH:mm") List<LocalTime> times) {
}
