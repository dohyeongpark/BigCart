package com.bigcart.server.order.dto;

import com.bigcart.server.global.validation.PlainText;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 주문 생성 요청. 앱 CreateOrderRequest 와 같은 모양이다.
 * 문 앞 배송만 있으므로 주소·위도·경도는 필수다. receiveType·lockerId 는 무시한다. TODO: 앱에서 필드를 지우면 제거
 *
 * @param items        CartService.MAX_KINDS 가지까지. 넘으면 서비스가 ORDER_ITEM_LIMIT_EXCEEDED 로 답한다
 * @param address      쇼퍼 화면에 그대로 보인다. 줄바꿈·보이지 않는 글자는 받지 않는다({@link PlainText}). requestNote 도 같다
 * @param requestNote  고객 요청 사항 (orders.request_note)
 * @param deliveryDate 배송 날짜(yyyy-MM-dd). deliveryTime 과 둘 다 보내거나 둘 다 뺀다. TODO: 앱이 보내기 시작하면 둘 다 필수로 바꾼다
 * @param deliveryTime 고객이 고른 희망 배송 시간(HH:mm). 오전 11시부터 오후 8시까지 정각
 * @param expectedAmount 고객이 주문서에서 본 결제 예정 금액(견적의 totalAmount). 서버가 계산한 금액과 다르면
 *                       ORDER_AMOUNT_CHANGED. 안 보내면 비교하지 않는다(옛 앱)
 * @param clientOrderKey 앱이 주문서마다 만드는 값(UUID). 같은 고객이 같은 값으로 다시 보내면 주문을 새로 만들지 않고
 *                       처음 만든 주문 번호를 돌려준다. 안 보내면 매번 새 주문이다(옛 앱)
 */
public record CreateOrderRequestDto(
        @NotNull Long storeId,
        String receiveType,
        @NotEmpty List<@NotNull @Valid OrderItemRequestDto> items,
        @NotBlank @Size(max = 255) @PlainText String address,
        @NotNull Double latitude,
        @NotNull Double longitude,
        Long lockerId,
        @Size(max = 255) @PlainText String requestNote,
        LocalDate deliveryDate,
        LocalTime deliveryTime,
        Integer expectedAmount,
        @Size(max = 64) String clientOrderKey) {
}
