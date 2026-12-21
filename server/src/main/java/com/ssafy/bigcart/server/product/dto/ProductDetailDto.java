package com.ssafy.bigcart.server.product.dto;

import java.util.List;

/**
 * 상품 상세. JSON 필드 이름은 안드로이드 core 의 ProductDetailDto 와 같다.
 *
 * @param description    상품 설명. 코스트코 몰 설명에서 배송 안내를 뺀 글자이고 줄은 \n 으로 나뉜다. 없으면 null
 * @param notices        상품정보제공 고시 항목(원산지, 보관방법 등)을 코스트코 몰 표시 순서로. 없으면 빈 목록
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
        List<ProductNoticeDto> notices,
        Double rating,
        int reviewCount,
        int orderCount,
        String storeName,
        String unitPriceLabel,
        ReviewSummaryDto reviewSummary,
        List<ProductReviewDto> reviews) {
}
