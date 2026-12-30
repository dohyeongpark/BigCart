package com.bigcart.server.product.service;

import com.bigcart.server.product.dto.PageResponseDto;
import com.bigcart.server.product.dto.ProductDetailDto;
import com.bigcart.server.product.dto.ProductListItemDto;

public interface ProductService {

    /**
     * 상품 목록. 두 매장 공통이라 storeId 와 상관없이 같은 목록이다.
     *
     * @param category 앱 상위 탭 이름(묶인 하위 카테고리 전체) 또는 하위 카테고리 이름. null 이면 전체
     * @param keyword  상품명·태그 검색어. null 이나 공백이면 전체. 글자 그대로 찾는다(% 와 _ 도 보통 글자)
     * @throws com.bigcart.server.global.error.BusinessException INVALID_INPUT: 다듬은 검색어가 50자를 넘거나
     *         category 가 30자를 넘거나 page·size 가 범위를 벗어난 경우
     */
    PageResponseDto<ProductListItemDto> getProducts(String category, String keyword, int page, int size);

    /** 없는 상품이면 NOT_FOUND. */
    ProductDetailDto getProduct(long productId);
}
