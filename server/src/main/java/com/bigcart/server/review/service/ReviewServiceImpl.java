package com.bigcart.server.review.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.product.dto.PageResponseDto;
import com.bigcart.server.product.dto.ProductReviewDto;
import com.bigcart.server.product.dto.ProductReviewRowDto;
import com.bigcart.server.product.mapper.ProductMapper;
import com.bigcart.server.product.service.ProductServiceImpl;
import com.bigcart.server.review.domain.ReviewContent;
import com.bigcart.server.review.domain.ReviewSort;
import com.bigcart.server.review.domain.ReviewWindow;
import com.bigcart.server.review.dto.ReviewCreateRequestDto;
import com.bigcart.server.review.dto.ReviewDto;
import com.bigcart.server.review.dto.ReviewRowDto;
import com.bigcart.server.review.dto.ReviewTargetRowDto;
import com.bigcart.server.review.dto.ReviewUpdateRequestDto;
import com.bigcart.server.review.dto.ReviewWriteWindowDto;
import com.bigcart.server.review.mapper.ReviewMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ReviewServiceImpl implements ReviewService {

    private final ReviewMapper mapper;
    private final ProductMapper productMapper;
    private final ReviewSummaryService summaryService;
    private final ReviewWindow window;
    private final Clock clock;

    public ReviewServiceImpl(ReviewMapper mapper, ProductMapper productMapper, ReviewSummaryService summaryService,
                             @Value("${bigcart.review.write-window-days:30}") int writeWindowDays,
                             @Value("${bigcart.review.edit-window-days:90}") int editWindowDays,
                             Clock clock) {
        this.mapper = mapper;
        this.productMapper = productMapper;
        this.summaryService = summaryService;
        this.window = new ReviewWindow(writeWindowDays, editWindowDays);
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponseDto<ProductReviewDto> getReviews(long productId, ReviewSort sort, int page, int size) {
        ProductServiceImpl.validatePage(page, size);
        // 상품 상세와 같은 기준: 없는 상품이나 빼는 카테고리(푸드코트) 상품은 NOT_FOUND
        if (productMapper.selectById(productId, ProductServiceImpl.EXCLUDED_CATEGORIES) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없어요.");
        }
        long total = mapper.countByProduct(productId);
        List<ProductReviewDto> content = mapper.selectPage(productId, sort, (long) page * size, size).stream()
                .map(ProductReviewRowDto::toDto)
                .toList();
        return PageResponseDto.of(content, page, size, total);
    }

    @Override
    public ReviewDto create(AuthUser user, long productId, ReviewCreateRequestDto request) {
        user.requireRole(Role.CUSTOMER);
        // 남의 주문 품목은 있는지 없는지도 알 수 없게 NOT_FOUND 로 답한다
        ReviewTargetRowDto target = mapper.selectTarget(request.orderItemId(), user.id());
        if (target == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "주문 품목을 찾을 수 없어요.");
        }
        if (target.productId() != productId) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "이 상품을 주문한 품목이 아니에요.");
        }
        if (!target.isReceived()) {
            throw new BusinessException(ErrorCode.INVALID_STATUS, "받은 상품에만 후기를 쓸 수 있어요.");
        }
        if (!window.canWrite(target.completedAt(), now())) {
            throw new BusinessException(ErrorCode.REVIEW_WRITE_EXPIRED);
        }
        String content = normalizedContent(request.content());
        mapper.lockProduct(productId);
        try {
            mapper.insert(user.id(), productId, request.orderItemId(), request.rating(), content);
        } catch (DuplicateKeyException e) {
            // 품목당 후기 하나는 uk_review_order_item 이 지킨다 (따로 미리 조회하지 않는다)
            throw new BusinessException(ErrorCode.REVIEW_ALREADY_WRITTEN);
        }
        // 새 후기는 요약에 "다시 만들기" 표시를 하지 않는다. 후기가 5개 늘 때마다 다시 만드는 규칙(A02)이 맡는다.
        mapper.recomputeProductStats(productId);
        return toDto(mapper.selectByOrderItemId(request.orderItemId()));
    }

    @Override
    @Transactional(readOnly = true)
    public ReviewDto getMine(AuthUser user, long reviewId) {
        return toDto(loadOwnReview(user, reviewId));
    }

    @Override
    @Transactional(readOnly = true)
    public ReviewWriteWindowDto writeWindow(LocalDateTime completedAt) {
        LocalDate until = window.writableUntil(completedAt);
        return new ReviewWriteWindowDto(until, ReviewWindow.isOpen(until, now()));
    }

    @Override
    public ReviewDto update(AuthUser user, long reviewId, ReviewUpdateRequestDto request) {
        ReviewRowDto review = loadOwnReview(user, reviewId);
        if (!window.canEdit(review.windowBaseAt(), now())) {
            throw new BusinessException(ErrorCode.REVIEW_EDIT_EXPIRED);
        }
        String content = normalizedContent(request.content());
        mapper.lockProduct(review.productId());
        mapper.update(reviewId, request.rating(), content);
        afterReviewChanged(review.productId());
        ReviewRowDto updated = mapper.selectById(reviewId);
        if (updated == null) {
            // 읽은 뒤 잠그기 전에 같은 사용자가 지운 경우
            throw new BusinessException(ErrorCode.NOT_FOUND, "후기를 찾을 수 없어요.");
        }
        return toDto(updated);
    }

    @Override
    public void delete(AuthUser user, long reviewId) {
        ReviewRowDto review = loadOwnReview(user, reviewId);
        removeReview(reviewId, review.productId());
    }

    /**
     * 후기 한 건을 지우고 뒤처리를 한다: 상품 행 잠금 → 삭제 → 평점·후기 수 다시 계산 → 요약 다시 만들기 표시.
     * 후기를 지우는 길은 모두 이 메서드를 거친다(작성자 삭제, 관리자 삭제). 트랜잭션 안에서 부른다.
     */
    private void removeReview(long reviewId, long productId) {
        mapper.lockProduct(productId);
        mapper.delete(reviewId);
        afterReviewChanged(productId);
    }

    /** 있던 후기가 고쳐지거나 지워진 뒤: 평점·후기 수를 다시 계산하고 요약을 다시 만들게 표시한다. 상품 행을 잠근 뒤에 부른다. */
    private void afterReviewChanged(long productId) {
        mapper.recomputeProductStats(productId);
        summaryService.reviewsChanged(productId);
    }

    /** 줄을 정리한 본문. 정리한 뒤에도 줄이 너무 많으면 INVALID_INPUT. */
    private static String normalizedContent(String raw) {
        String content = ReviewContent.normalize(raw);
        if (ReviewContent.exceedsLineLimit(content)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "후기는 " + ReviewContent.MAX_LINES + "줄까지 쓸 수 있어요.");
        }
        return content;
    }

    private ReviewDto toDto(ReviewRowDto review) {
        LocalDate editableUntil = window.editableUntil(review.windowBaseAt());
        return review.toDto(editableUntil, ReviewWindow.isOpen(editableUntil, now()));
    }

    /** 한국 시각. 주문 완료 시각(DB 의 NOW(), 한국 시간대)과 같은 기준이다. */
    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** 고객 본인 후기만 돌려준다. 없으면 NOT_FOUND, 남의 후기면 FORBIDDEN. */
    private ReviewRowDto loadOwnReview(AuthUser user, long reviewId) {
        user.requireRole(Role.CUSTOMER);
        ReviewRowDto review = mapper.selectById(reviewId);
        if (review == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "후기를 찾을 수 없어요.");
        }
        if (review.userId() != user.id()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "내가 쓴 후기만 고치거나 지울 수 있어요.");
        }
        return review;
    }

    @Override
    public ReviewRowDto deleteByAdmin(long reviewId) {
        ReviewRowDto found = mapper.selectById(reviewId);
        if (found == null) {
            return null;
        }
        // 작성자 삭제와 같은 순서: 상품 행, 그다음 후기 행.
        mapper.lockProduct(found.productId());
        // 잠그기 전에 읽은 값은 그사이 작성자가 고치거나 지웠을 수 있다. 잠그고 지금 값을 다시 읽는다.
        ReviewRowDto review = mapper.lockById(reviewId);
        if (review == null) {
            return null;
        }
        // 삭제·평점 다시 계산·요약 다시 만들기 표시는 작성자 삭제와 같은 길로 한다(상품 행은 위에서 이미 잠갔다).
        removeReview(reviewId, review.productId());
        return review;
    }
}
