package com.bigcart.server.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 견적 요청. 앱 QuoteRequest 와 같은 모양이다.
 * receiveType·lockerId 는 앱이 보내지만 서버는 무시한다 (수령 방식은 문 앞 배송 하나). TODO: 앱에서 필드를 지우면 제거
 *
 * @param items     CartService.MAX_KINDS 가지까지. 넘으면 서비스가 ORDER_ITEM_LIMIT_EXCEEDED 로 답한다(본문 크기는 64KB 상한이 막는다)
 * @param latitude  배송지 위도. 위도·경도가 둘 다 있을 때만 20km 판정을 한다
 */
public record QuoteRequestDto(
        @NotNull Long storeId,
        String receiveType,
        @NotEmpty List<@NotNull @Valid OrderItemRequestDto> items,
        String address,
        Double latitude,
        Double longitude,
        Long lockerId) {
}
