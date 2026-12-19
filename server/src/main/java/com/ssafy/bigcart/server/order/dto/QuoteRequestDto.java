package com.ssafy.bigcart.server.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 견적 요청. 앱 QuoteRequest 와 같은 모양이다.
 * receiveType·lockerId 는 앱이 보내지만 서버는 무시한다 (수령 방식은 문 앞 배송 하나). TODO: 앱에서 필드를 지우면 제거
 *
 * @param latitude  배송지 위도. 위도·경도가 둘 다 있을 때만 20km 판정을 한다
 */
public record QuoteRequestDto(
        @NotNull Long storeId,
        String receiveType,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid OrderItemRequestDto> items,
        String address,
        Double latitude,
        Double longitude,
        Long lockerId) {
}
