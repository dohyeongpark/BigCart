package com.bigcart.server.splitroom.dto;

import com.bigcart.server.global.validation.PlainText;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 소분 방 참여(주문) 요청. 배송 날짜는 방에 정해져 있고 시간대는 정하지 않는다.
 *
 * @param items          고른 상품과 낱개 수. 방의 상품 중 사고 싶은 것만 넣는다.
 *                       {@link CreateSplitRoomRequestDto#MAX_PRODUCTS}개까지
 * @param address        쇼퍼 화면에 그대로 보인다. 줄바꿈·보이지 않는 글자는 받지 않는다({@link PlainText}).
 *                       requestNote 도 같다
 * @param expectedAmount 고객이 금액 확인에서 본 결제 금액(totalAmount). 서버가 계산한 금액과 다르면
 *                       ORDER_AMOUNT_CHANGED. 안 보내면 비교하지 않는다(옛 앱)
 */
public record JoinSplitRoomRequestDto(
        @NotEmpty @Size(max = CreateSplitRoomRequestDto.MAX_PRODUCTS) List<@NotNull @Valid SplitItemRequestDto> items,
        @NotBlank @Size(max = 255) @PlainText String address,
        @NotNull Double latitude,
        @NotNull Double longitude,
        @Size(max = 255) @PlainText String requestNote,
        Integer expectedAmount) {
}
