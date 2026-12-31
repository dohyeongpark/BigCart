package com.bigcart.server.product.service;

import com.bigcart.server.product.dto.PageResponseDto;
import com.bigcart.server.product.dto.ProductDetailDto;
import com.bigcart.server.product.dto.ProductDto;
import com.bigcart.server.product.dto.ProductListItemDto;
import java.util.List;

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

    /**
     * 고객에게 보여 주는 상품인지 확인한다. 없거나 빼는 카테고리(푸드코트)면 NOT_FOUND.
     * 후기 목록처럼 상품 상세를 열지 않고 존재만 볼 때 쓴다.
     */
    void requireVisible(long productId);

    /**
     * 보여 주는 상품이면 행을 공유 잠금으로 읽는다. 없거나 빼는 카테고리면 NOT_FOUND.
     * 장바구니·찜에 행을 넣기 전에 불러 잠금 순서를 주문 저장·배달 완료와 같은 상품 → 회원으로 맞춘다.
     * 부른 쪽의 트랜잭션에 합류해야 잠금이 커밋까지 간다.
     */
    void lockVisibleForShare(long productId);

    /** 빼는 카테고리를 뺀 전체 상품. A01 카탈로그 스냅샷이 쓴다. */
    List<ProductDto> listVisibleProducts();
}
