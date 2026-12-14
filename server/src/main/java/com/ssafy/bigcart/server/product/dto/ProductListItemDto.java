package com.ssafy.bigcart.server.product.dto;

/**
 * 상품 목록의 상품 한 개. JSON 필드 이름은 안드로이드 core 의 ProductDto 와 같다.
 *
 * @param unit       포장 용량 (product.unit_desc)
 * @param orderCount 누적 주문 수 (product.total_order_count)
 */
public record ProductListItemDto(
        long id,
        String name,
        String category,
        int price,
        String imageUrl,
        String unit,
        int orderCount) {

    public static ProductListItemDto from(ProductDto p) {
        return new ProductListItemDto(p.getId(), p.getName(), p.getCategory(), p.getPrice(),
                p.getImage(), p.getUnitDesc(), p.getTotalOrderCount());
    }
}
