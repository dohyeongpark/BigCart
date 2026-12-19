package com.ssafy.bigcart.server.catalog.dto;

import java.util.List;

/** A01 카탈로그 스냅샷의 상품 한 개. JSON 필드 이름은 안드로이드 core 의 CatalogItemDto 와 같다. */
public record CatalogItemDto(
        long id,
        String name,
        String category,
        int price,
        /** 포장 용량. 예: "1.13kg" */
        String unitDesc,
        /** 누적 주문 수량. 규칙 기반 추천이 이 값으로 정렬한다. 수령 완료 때 오르고, 앱 캐시에는 새벽 버전 올리기 뒤에 반영된다. */
        int popularity,
        List<String> keywords,
        /** 상품 사진 주소(product.image). 없으면 null */
        String imageUrl) {
}
