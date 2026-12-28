package com.bigcart.server.splitroom.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 내 수량 수정 요청.
 *
 * @param items 더할 수량이 아니라 최종 수량. 뺀 상품은 사지 않는 것이 된다.
 *              {@link CreateSplitRoomRequestDto#MAX_PRODUCTS}개까지
 */
public record ChangeSplitItemsRequestDto(
        @NotEmpty @Size(max = CreateSplitRoomRequestDto.MAX_PRODUCTS) List<@NotNull @Valid SplitItemRequestDto> items) {
}
