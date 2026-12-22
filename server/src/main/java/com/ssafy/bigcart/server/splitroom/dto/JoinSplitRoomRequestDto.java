package com.ssafy.bigcart.server.splitroom.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 소분 방 참여(주문) 요청. 배송 날짜는 방에 정해져 있고 시간대는 정하지 않는다.
 *
 * @param items 고른 상품과 낱개 수. 방의 상품 중 사고 싶은 것만 넣는다
 */
public record JoinSplitRoomRequestDto(
        @NotEmpty List<@NotNull @Valid SplitItemRequestDto> items,
        @NotBlank @Size(max = 255) String address,
        @NotNull Double latitude,
        @NotNull Double longitude,
        @Size(max = 255) String requestNote) {
}
