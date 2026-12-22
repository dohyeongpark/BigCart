package com.ssafy.bigcart.server.splitroom.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 내 수량 수정 요청.
 *
 * @param items 더할 수량이 아니라 최종 수량. 뺀 상품은 사지 않는 것이 된다
 */
public record ChangeSplitItemsRequestDto(@NotEmpty List<@NotNull @Valid SplitItemRequestDto> items) {
}
