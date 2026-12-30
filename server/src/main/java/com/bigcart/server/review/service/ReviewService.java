package com.bigcart.server.review.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.product.dto.PageResponseDto;
import com.bigcart.server.product.dto.ProductReviewDto;
import com.bigcart.server.review.domain.ReviewSort;
import com.bigcart.server.review.dto.ReviewCreateRequestDto;
import com.bigcart.server.review.dto.ReviewDto;
import com.bigcart.server.review.dto.ReviewRowDto;
import com.bigcart.server.review.dto.ReviewUpdateRequestDto;
import com.bigcart.server.review.dto.ReviewWriteWindowDto;
import java.time.LocalDateTime;

/**
 * 상품 후기 F10~F13. 목록은 누구나 보고, 쓰기·수정·삭제는 고객(CUSTOMER)만 한다.
 * 후기가 바뀌면 같은 트랜잭션에서 상품 평점·후기 수(product.rating_avg, review_count)를 다시 계산한다.
 * 쓰기는 배달 완료일부터 30일, 고치기는 90일까지 되고(설정값, review/domain/ReviewWindow) 지우기는 기한이 없다.
 */
public interface ReviewService {

    /** 상품 후기 한 페이지. 작성자 이름은 가린다. 없는 상품이거나 고객에게 안 보이는 상품이면 NOT_FOUND. */
    PageResponseDto<ProductReviewDto> getReviews(long productId, ReviewSort sort, int page, int size);

    /**
     * 받은 품목(주문 COMPLETED, 품목 PICKED)에 후기를 쓴다.
     * 내 주문 품목이 아니면 NOT_FOUND, 다른 상품의 품목이면 INVALID_INPUT, 받지 않은 품목이면 INVALID_STATUS,
     * 쓰기 기한이 지났으면 REVIEW_WRITE_EXPIRED, 이미 후기를 쓴 품목이면 REVIEW_ALREADY_WRITTEN.
     */
    ReviewDto create(AuthUser user, long productId, ReviewCreateRequestDto request);

    /** 내가 쓴 후기 한 건. 없으면 NOT_FOUND, 남의 후기면 FORBIDDEN. */
    ReviewDto getMine(AuthUser user, long reviewId);

    /**
     * 배달 완료 시각이 completedAt 인 주문의 품목에 후기를 쓸 수 있는 기한. 주문 상세가 받은 품목마다 붙인다.
     * DB 를 읽지 않는다.
     */
    ReviewWriteWindowDto writeWindow(LocalDateTime completedAt);

    /** 없으면 NOT_FOUND, 남의 후기면 FORBIDDEN, 고치기 기한이 지났으면 REVIEW_EDIT_EXPIRED. */
    ReviewDto update(AuthUser user, long reviewId, ReviewUpdateRequestDto request);

    /** 없으면 NOT_FOUND, 남의 후기면 FORBIDDEN. */
    void delete(AuthUser user, long reviewId);

    /**
     * 관리자 웹: 누가 쓴 후기든 지우고(탈퇴한 회원의 후기, 시드 후기 포함) 상품 평점·후기 수를 다시 계산한다.
     * 작성자 삭제와 같은 순서로 잠근다. 지운 후기를 지우기 직전의 값으로 돌려주고, 이미 없으면 null.
     * 사유를 남기고 작성자에게 알리는 일은 부르는 쪽(ReviewReportService.remove)이 같은 트랜잭션에서 한다.
     */
    ReviewRowDto deleteByAdmin(long reviewId);
}
