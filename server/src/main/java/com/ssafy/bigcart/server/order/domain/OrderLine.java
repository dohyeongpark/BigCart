package com.ssafy.bigcart.server.order.domain;

/** 주문 품목 한 줄. 상품명과 단가는 주문 시점 값이고 order_item 에 그대로 복사한다. */
public record OrderLine(long productId, String productName, int unitPrice, int quantity) {
}
