package com.ssafy.bigcart.server.splitroom.dto;

import com.ssafy.bigcart.server.splitroom.domain.SplitUnitPrice;

/** 나눌 수 있는 상품 한 행. 가격과 낱개 수는 지금 상품 값이다. */
public record SplitProductRowDto(
        long id,
        String name,
        String spec,
        String imageUrl,
        int bundlePrice,
        int bundleCount) {

    public int unitPrice() {
        return SplitUnitPrice.of(bundlePrice, bundleCount);
    }

    public SplitProductDto toDto() {
        return new SplitProductDto(id, name, spec, imageUrl, bundlePrice, bundleCount, unitPrice());
    }
}
