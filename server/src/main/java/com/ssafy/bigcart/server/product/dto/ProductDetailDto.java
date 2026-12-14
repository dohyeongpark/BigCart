package com.ssafy.bigcart.server.product.dto;

import java.util.List;

/**
 * 상품 상세. JSON 필드 이름은 안드로이드 core 의 ProductDetailDto 와 같다.
 *
 * @param description    상품 설명. product 테이블에 컬럼이 없어 지금은 null
 * @param rating         평균 평점. 후기가 없으면 null
 * @param storeName      상품이 두 매장 공통이라 null (앱은 null 이면 "매장" 으로 표시)
 * @param unitPriceLabel "100g당 1,139원", "개당 749원" 같은 단위 가격 문구. 단위 가격이 없으면 null
 * @param reviewSummary  A02 요약. 후기 5개 미만이거나 아직 만들지 못했으면 null(앱은 카드를 숨긴다)
 * @param reviews        최신 후기 몇 개
 */
public record ProductDetailDto(
        long id,
        String name,
        String category,
        int price,
        String imageUrl,
        String unit,
        String description,
        Double rating,
        int reviewCount,
        int orderCount,
        String storeName,
        String unitPriceLabel,
        ReviewSummaryDto reviewSummary,
        List<ProductReviewDto> reviews) {
}
