package com.ssafy.bigcart.server.splitroom.dto;

/**
 * 금액 확인의 상품 한 줄.
 *
 * @param amount 개당 가격 × 낱개 수
 */
public record SplitQuoteItemDto(long productId, int quantity, int unitPrice, int amount) {
}
