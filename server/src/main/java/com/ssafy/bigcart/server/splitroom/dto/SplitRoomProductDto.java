package com.ssafy.bigcart.server.splitroom.dto;

/**
 * 방에서 나누는 상품 하나와 그 참여 현황.
 *
 * @param product        이름·규격·사진은 지금 상품 값, 가격과 낱개 수는 방을 만든 때의 값
 * @param collectedCount 지금까지 모인 낱개 수
 * @param myQuantity     내가 고른 낱개 수. 고르지 않았으면 0
 */
public record SplitRoomProductDto(SplitProductDto product, int collectedCount, int myQuantity) {
}
