package com.ssafy.bigcart.server.review.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.product.dto.PageResponseDto;
import com.ssafy.bigcart.server.product.dto.ProductReviewDto;
import com.ssafy.bigcart.server.product.dto.ProductReviewRowDto;
import com.ssafy.bigcart.server.product.mapper.ProductMapper;
import com.ssafy.bigcart.server.product.service.ProductServiceImpl;
import com.ssafy.bigcart.server.review.domain.ReviewSort;
import com.ssafy.bigcart.server.review.dto.ReviewCreateRequestDto;
import com.ssafy.bigcart.server.review.dto.ReviewDto;
import com.ssafy.bigcart.server.review.dto.ReviewRowDto;
import com.ssafy.bigcart.server.review.dto.ReviewTargetRowDto;
import com.ssafy.bigcart.server.review.dto.ReviewUpdateRequestDto;
import com.ssafy.bigcart.server.review.mapper.ReviewMapper;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ReviewServiceImpl implements ReviewService {

    private final ReviewMapper mapper;
    private final ProductMapper productMapper;

    public ReviewServiceImpl(ReviewMapper mapper, ProductMapper productMapper) {
        this.mapper = mapper;
        this.productMapper = productMapper;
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
        mapper.lockProduct(productId);
        try {
            mapper.insert(user.id(), productId, request.orderItemId(), request.rating(), request.content().strip());
        } catch (DuplicateKeyException e) {
            // 품목당 후기 하나는 uk_review_order_item 이 지킨다 (따로 미리 조회하지 않는다)
            throw new BusinessException(ErrorCode.REVIEW_ALREADY_WRITTEN);
        }
        mapper.recomputeProductStats(productId);
        return mapper.selectByOrderItemId(request.orderItemId()).toDto();
    }

    @Override
    public ReviewDto update(AuthUser user, long reviewId, ReviewUpdateRequestDto request) {
        ReviewRowDto review = loadOwnReview(user, reviewId);
        mapper.lockProduct(review.productId());
        mapper.update(reviewId, request.rating(), request.content().strip());
        mapper.recomputeProductStats(review.productId());
        ReviewRowDto updated = mapper.selectById(reviewId);
        if (updated == null) {
            // 읽은 뒤 잠그기 전에 같은 사용자가 지운 경우
            throw new BusinessException(ErrorCode.NOT_FOUND, "후기를 찾을 수 없어요.");
        }
        return updated.toDto();
    }

    @Override
    public void delete(AuthUser user, long reviewId) {
        ReviewRowDto review = loadOwnReview(user, reviewId);
        mapper.lockProduct(review.productId());
        mapper.delete(reviewId);
        mapper.recomputeProductStats(review.productId());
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
}
