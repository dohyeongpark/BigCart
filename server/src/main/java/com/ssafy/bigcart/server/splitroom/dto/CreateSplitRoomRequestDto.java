package com.ssafy.bigcart.server.splitroom.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 방 만들기 요청. 낱개 수와 개당 가격은 서버가 상품 값으로 정한다.
 *
 * @param title      30자까지. 비우면 "함께 나눠요"
 * @param productIds 나눌 상품 1~5개. 서로 달라야 한다. TODO: 5개는 임시값이다(한 방을 채울 수 있는 만큼으로 정한다)
 */
public record CreateSplitRoomRequestDto(
        @Size(max = 30) String title,
        @NotNull Long storeId,
        @NotEmpty @Size(max = 5) List<@NotNull Long> productIds) {
}
