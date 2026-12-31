package com.bigcart.server.product.domain;

import java.util.List;

/**
 * 고객에게 보여 주는 상품의 기준. 상품 목록·상세, 장바구니, 찜, 후기, 주문, A01 카탈로그가 같이 쓴다.
 * 푸드코트 메뉴는 진열대에서 집는 상품이 아니라 카운터에서 주문하는 메뉴라서 뺀다.
 * 이 목록을 바꾸면 카탈로그 스냅샷 내용이 바뀌므로 app_setting.catalog_version 도 함께 올린다.
 */
public final class ProductVisibility {

    /** 고객 상품 목록·주문·카탈로그에서 빼는 카테고리. */
    public static final List<String> EXCLUDED_CATEGORIES = List.of("푸드코트");

    private ProductVisibility() {
    }
}
