package com.ssafy.bigcart.server.splitroom.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 방 만들기 요청. 낱개 수와 개당 가격은 서버가 상품 값으로 정한다.
 *
 * @param title 30자까지. 비우면 "함께 나눠요"
 */
public record CreateSplitRoomRequestDto(
        @Size(max = 30) String title,
        @NotNull Long storeId,
        @NotNull Long productId) {
}
