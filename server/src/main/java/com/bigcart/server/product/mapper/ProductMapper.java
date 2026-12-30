package com.bigcart.server.product.mapper;

import com.bigcart.server.product.dto.ProductDto;
import com.bigcart.server.product.dto.ProductNoticeDto;
import com.bigcart.server.product.dto.ProductReviewRowDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** SQL 위치: src/main/resources/mapper/product/ProductMapper.xml */
@Mapper
public interface ProductMapper {

    /** 주어진 카테고리를 뺀 전체 상품을 id 순으로 조회한다. 빈 목록이면 아무것도 빼지 않는다. */
    List<ProductDto> selectAllExcludingCategories(@Param("excludedCategories") List<String> excludedCategories);

    /**
     * 상품 목록 한 페이지. 누적 주문 수 내림차순(같으면 id 순)이라 첫 페이지가 곧 인기 상품이다.
     *
     * @param categories 이 카테고리 중 하나인 상품만. null 이면 전체
     * @param keyword    상품명 또는 태그에 들어 있는 글자. null 이면 전체.
     *                   LIKE 패턴에 그대로 들어가므로 ProductSearchRule.escapeLike 를 거친 값을 넘긴다
     */
    List<ProductDto> selectPage(@Param("categories") List<String> categories,
                                @Param("excludedCategories") List<String> excludedCategories,
                                @Param("keyword") String keyword,
                                @Param("offset") long offset,
                                @Param("limit") int limit);

    /** selectPage 와 같은 조건의 전체 개수. */
    long count(@Param("categories") List<String> categories,
               @Param("excludedCategories") List<String> excludedCategories,
               @Param("keyword") String keyword);

    /** 빼는 카테고리의 상품이거나 없는 상품이면 null. */
    ProductDto selectById(@Param("productId") long productId,
                          @Param("excludedCategories") List<String> excludedCategories);

    /**
     * 상품 행을 공유 잠금으로 읽는다. 빼는 카테고리의 상품이거나 없는 상품이면 null.
     * 장바구니·찜에 행을 넣기 전에 불러 잠금 순서를 주문 저장·배달 완료와 같은 상품 → 회원으로 맞춘다.
     */
    Long lockVisibleForShare(@Param("productId") long productId,
                             @Param("excludedCategories") List<String> excludedCategories);

    /** 최신 후기 limit 개. 작성자 닉네임과 실명을 같이 읽는다 (표시 이름은 ProductReviewRowDto.toDto 가 고른다). */
    List<ProductReviewRowDto> selectRecentReviews(@Param("productId") long productId, @Param("limit") int limit);

    /** 상품 설명. 설명이 없는 상품이면 null. */
    String selectDescription(@Param("productId") long productId);

    /** 상품정보제공 고시 항목을 코스트코 몰 표시 순서(seq)로. 없으면 빈 목록. */
    List<ProductNoticeDto> selectNotices(@Param("productId") long productId);
}
