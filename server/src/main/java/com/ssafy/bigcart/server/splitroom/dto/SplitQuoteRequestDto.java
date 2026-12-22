package com.ssafy.bigcart.server.splitroom.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 수량별 금액 요청.
 *
 * @param quantity 낱개 수. 이미 참여했으면 바꿀 최종 수량
 * @param latitude 배송지 위도. 위도·경도가 둘 다 있을 때만 20km 판정을 한다
 */
public record SplitQuoteRequestDto(@NotNull @Positive Integer quantity, Double latitude, Double longitude) {
}
