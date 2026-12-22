package com.ssafy.bigcart.server.splitroom.dto;

/**
 * 나눌 묶음 상품.
 *
 * @param spec        묶음 규격 (product.unit_desc). 예: 120g x 30개
 * @param bundlePrice 묶음 가격
 * @param bundleCount 묶음을 나누는 낱개 수
 * @param unitPrice   개당 가격. 묶음 가격 ÷ 낱개 수, 100원 단위로 올림
 */
public record SplitProductDto(
        long id,
        String name,
        String spec,
        String imageUrl,
        int bundlePrice,
        int bundleCount,
        int unitPrice) {
}
