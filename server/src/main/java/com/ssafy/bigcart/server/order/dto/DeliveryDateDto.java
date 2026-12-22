package com.ssafy.bigcart.server.order.dto;

import java.time.LocalDate;
import java.util.List;

/** 고를 수 있는 배송 날짜 하루와 그날의 시간대. 마감된 시간대도 closed=true 로 함께 준다. */
public record DeliveryDateDto(LocalDate date, List<DeliverySlotDto> slots) {
}
