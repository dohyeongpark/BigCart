package com.bigcart.server.splitroom.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 방 만들기 요청. 낱개 수와 개당 가격은 서버가 상품 값으로 정한다.
 *
 * @param title      30자까지. 비우면 "함께 나눠요"
 * @param productIds 나눌 상품 1~5개({@link #MAX_PRODUCTS}). 서로 달라야 한다
 */
public record CreateSplitRoomRequestDto(
        @Size(max = 30) String title,
        @NotNull Long storeId,
        @NotEmpty @Size(max = CreateSplitRoomRequestDto.MAX_PRODUCTS) List<@NotNull Long> productIds) {

    /**
     * 방 하나에 담는 상품 수의 상한. 고객은 방의 상품 중에서만 고르므로 금액 확인·참여·수량 수정 요청의 품목(items)도
     * 이 수까지만 받는다. TODO: 5개는 임시값이다(한 방을 채울 수 있는 만큼으로 정한다)
     */
    public static final int MAX_PRODUCTS = 5;
}
