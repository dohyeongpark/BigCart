package com.ssafy.bigcart.server.review.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.product.dto.PageResponseDto;
import com.ssafy.bigcart.server.product.dto.ProductReviewDto;
import com.ssafy.bigcart.server.review.domain.ReviewSort;
import com.ssafy.bigcart.server.review.dto.ReviewCreateRequestDto;
import com.ssafy.bigcart.server.review.dto.ReviewDto;
import com.ssafy.bigcart.server.review.dto.ReviewUpdateRequestDto;

/**
 * 상품 후기 F10~F13. 목록은 누구나 보고, 쓰기·수정·삭제는 고객(CUSTOMER)만 한다.
 * 후기가 바뀌면 같은 트랜잭션에서 상품 평점·후기 수(product.rating_avg, review_count)를 다시 계산한다.
 */
public interface ReviewService {

    /** 상품 후기 한 페이지. 작성자 이름은 가린다. 없는 상품이거나 고객에게 안 보이는 상품이면 NOT_FOUND. */
    PageResponseDto<ProductReviewDto> getReviews(long productId, ReviewSort sort, int page, int size);

    /**
     * 받은 품목(주문 COMPLETED, 품목 PICKED)에 후기를 쓴다.
     * 내 주문 품목이 아니면 NOT_FOUND, 다른 상품의 품목이면 INVALID_INPUT, 받지 않은 품목이면 INVALID_STATUS,
     * 이미 후기를 쓴 품목이면 REVIEW_ALREADY_WRITTEN.
     */
    ReviewDto create(AuthUser user, long productId, ReviewCreateRequestDto request);

    /** 없으면 NOT_FOUND, 남의 후기면 FORBIDDEN. */
    ReviewDto update(AuthUser user, long reviewId, ReviewUpdateRequestDto request);

    /** 없으면 NOT_FOUND, 남의 후기면 FORBIDDEN. */
    void delete(AuthUser user, long reviewId);
}
