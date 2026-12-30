package com.bigcart.server.review.controller;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.LoginUser;
import com.bigcart.server.product.dto.PageResponseDto;
import com.bigcart.server.product.dto.ProductReviewDto;
import com.bigcart.server.review.domain.ReviewSort;
import com.bigcart.server.review.dto.ReviewCreateRequestDto;
import com.bigcart.server.review.dto.ReviewDto;
import com.bigcart.server.review.dto.ReviewUpdateRequestDto;
import com.bigcart.server.review.service.ReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Review", description = "상품 후기 목록 (인증 없음)·작성·한 건 조회·수정·삭제 (고객 본인)")
@RestController
@RequestMapping("/api")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @Operation(summary = "후기 목록 (F11)", description = "작성자 이름은 가린다. 없는 상품이면 404")
    @GetMapping("/products/{productId}/reviews")
    public PageResponseDto<ProductReviewDto> getReviews(
            @PathVariable long productId,
            @Parameter(description = "LATEST(최신순, 기본)·HIGHEST(별점 높은 순)·LOWEST(별점 낮은 순). 대소문자 무관")
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reviewService.getReviews(productId, ReviewSort.from(sort), page, size);
    }

    @Operation(summary = "후기 작성 (F10)",
            description = "받은 품목(주문 COMPLETED, 품목 PICKED)만, 배달 완료일부터 30일까지. 내 주문 품목이 아니면 404, "
                    + "다른 상품의 품목이면 INVALID_INPUT, 받지 않은 품목이면 INVALID_STATUS, 기한이 지났으면 409 REVIEW_WRITE_EXPIRED, "
                    + "이미 쓴 품목이면 409 REVIEW_ALREADY_WRITTEN")
    @PostMapping("/products/{productId}/reviews")
    public ReviewDto create(@LoginUser AuthUser user, @PathVariable long productId,
                            @Valid @RequestBody ReviewCreateRequestDto request) {
        return reviewService.create(user, productId, request);
    }

    @Operation(summary = "내 후기 한 건", description = "본인 후기만. 남의 후기면 403, 없으면 404. "
            + "editable·editableUntil 로 고칠 수 있는지와 마지막 날을 준다")
    @GetMapping("/reviews/{reviewId}")
    public ReviewDto getMine(@LoginUser AuthUser user, @PathVariable long reviewId) {
        return reviewService.getMine(user, reviewId);
    }

    @Operation(summary = "후기 수정 (F12)", description = "본인 후기만, 배달 완료일부터 90일까지. 남의 후기면 403, 없으면 404, "
            + "기한이 지났으면 409 REVIEW_EDIT_EXPIRED")
    @PutMapping("/reviews/{reviewId}")
    public ReviewDto update(@LoginUser AuthUser user, @PathVariable long reviewId,
                            @Valid @RequestBody ReviewUpdateRequestDto request) {
        return reviewService.update(user, reviewId, request);
    }

    @Operation(summary = "후기 삭제 (F13)", description = "본인 후기만. 남의 후기면 403, 없으면 404")
    @DeleteMapping("/reviews/{reviewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@LoginUser AuthUser user, @PathVariable long reviewId) {
        reviewService.delete(user, reviewId);
    }
}
