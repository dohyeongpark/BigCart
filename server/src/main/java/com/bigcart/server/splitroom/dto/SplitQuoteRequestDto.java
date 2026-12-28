package com.bigcart.server.splitroom.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 수량별 금액 요청.
 *
 * @param items    고른 상품과 낱개 수. 이미 참여했으면 바꿀 최종 수량.
 *                 {@link CreateSplitRoomRequestDto#MAX_PRODUCTS}개까지
 * @param latitude 배송지 위도. 위도·경도가 둘 다 있을 때만 20km 판정을 한다
 */
public record SplitQuoteRequestDto(
        @NotEmpty @Size(max = CreateSplitRoomRequestDto.MAX_PRODUCTS) List<@NotNull @Valid SplitItemRequestDto> items,
        Double latitude,
        Double longitude) {
}
