package com.ssafy.bigcart.server.product.service;

import com.ssafy.bigcart.server.product.dto.PageResponseDto;
import com.ssafy.bigcart.server.product.dto.ProductDetailDto;
import com.ssafy.bigcart.server.product.dto.ProductListItemDto;

public interface ProductService {

    /**
     * 상품 목록. 두 매장 공통이라 storeId 와 상관없이 같은 목록이다.
     *
     * @param category 앱 상위 탭 이름(묶인 하위 카테고리 전체) 또는 하위 카테고리 이름. null 이면 전체
     * @param keyword  상품명·태그 검색어. null 이나 공백이면 전체
     */
    PageResponseDto<ProductListItemDto> getProducts(String category, String keyword, int page, int size);

    /** 없는 상품이면 NOT_FOUND. */
    ProductDetailDto getProduct(long productId);
}
