package com.bigcart.server.order.dto;

import java.time.LocalDate;

/**
 * 주문 상세의 품목. 앱 OrderItemDto 와 같은 모양에 orderItemId·reviewId 를 더 준다
 * (앱은 모르는 필드를 무시한다).
 *
 * @param name            주문 시점 상품명 (order_item.product_name)
 * @param price           주문 시점 단가 (order_item.unit_price)
 * @param status          PENDING / PICKED / SOLD_OUT
 * @param orderItemId     후기를 쓸 때 보내는 주문 품목 id (order_item.id)
 * @param reviewId        이 품목에 쓴 후기 id. 아직 안 썼으면 null (앱은 "후기 쓰기"·"후기 수정" 을 고른다)
 * @param imageUrl        상품 사진 주소 (product.image). 없으면 null
 * @param reviewableUntil 후기를 쓸 수 있는 마지막 날(한국 날짜). 받은 품목(수령 완료 주문의 PICKED)이 아니면 null.
 *                        이미 후기를 쓴 품목에도 준다(지우고 다시 쓰는 것도 이날까지 된다)
 * @param reviewable      지금 후기를 쓸 수 있는지: 받은 품목이고, 아직 안 썼고, 기한 안일 때 true.
 *                        앱은 날짜를 계산하지 않고 이 값으로 "후기 쓰기" 버튼을 보여 준다
 */
public record OrderItemDto(
        long productId,
        String name,
        int quantity,
        int price,
        String status,
        long orderItemId,
        Long reviewId,
        String imageUrl,
        LocalDate reviewableUntil,
        boolean reviewable) {

    /** 매퍼(OrderMapper.xml 의 itemMap)가 쓰는 생성자. 후기 기한은 서비스가 {@link #withReviewWindow} 로 붙인다. */
    public OrderItemDto(long productId, String name, int quantity, int price, String status,
                        long orderItemId, Long reviewId, String imageUrl) {
        this(productId, name, quantity, price, status, orderItemId, reviewId, imageUrl, null, false);
    }

    /** 받은 품목에 후기 쓰기 기한을 붙인다. open 은 지금 기한 안인지다. */
    public OrderItemDto withReviewWindow(LocalDate until, boolean open) {
        return new OrderItemDto(productId, name, quantity, price, status, orderItemId, reviewId, imageUrl,
                until, open && reviewId == null);
    }
}
