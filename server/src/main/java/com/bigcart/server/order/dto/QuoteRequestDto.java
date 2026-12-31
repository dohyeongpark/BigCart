package com.bigcart.server.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 견적 요청. 앱 QuoteRequest 와 같은 모양이다.
 * 수령 방식은 문 앞 배송 하나다. 옛 앱이 보내는 receiveType·lockerId 는 DTO 에 없고, Jackson 이 모르는 필드로 무시한다.
 *
 * @param items     CartService.MAX_KINDS 가지까지. 넘으면 서비스가 ORDER_ITEM_LIMIT_EXCEEDED 로 답한다(본문 크기는 64KB 상한이 막는다)
 * @param latitude  배송지 위도. 위도·경도가 둘 다 있을 때만 20km 판정을 한다
 */
public record QuoteRequestDto(
        @NotNull Long storeId,
        @NotEmpty List<@NotNull @Valid OrderItemRequestDto> items,
        String address,
        Double latitude,
        Double longitude) {
}
