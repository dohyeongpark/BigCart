package com.ssafy.bigcart.server.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 주문 생성 요청. 앱 CreateOrderRequest 와 같은 모양이다.
 * 문 앞 배송만 있으므로 주소·위도·경도는 필수다. receiveType·lockerId 는 무시한다. TODO: 앱에서 필드를 지우면 제거
 *
 * @param requestNote 고객 요청 사항 (orders.request_note)
 */
public record CreateOrderRequestDto(
        @NotNull Long storeId,
        String receiveType,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid OrderItemRequestDto> items,
        @NotBlank @Size(max = 255) String address,
        @NotNull Double latitude,
        @NotNull Double longitude,
        Long lockerId,
        @Size(max = 255) String requestNote) {
}
