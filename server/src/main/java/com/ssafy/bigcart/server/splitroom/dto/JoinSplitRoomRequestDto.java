package com.ssafy.bigcart.server.splitroom.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 소분 방 참여(주문) 요청. 배송 날짜는 방에 정해져 있고 시간대는 정하지 않는다.
 *
 * @param quantity 낱개 수
 */
public record JoinSplitRoomRequestDto(
        @NotNull @Positive Integer quantity,
        @NotBlank @Size(max = 255) String address,
        @NotNull Double latitude,
        @NotNull Double longitude,
        @Size(max = 255) String requestNote) {
}
