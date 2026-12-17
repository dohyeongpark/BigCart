package com.ssafy.bigcart.server.review.dto;

import java.time.LocalDateTime;

/**
 * 작성·수정한 내 후기. 목록에서 보이는 모양(작성자 닉네임 또는 가린 이름)은 ProductReviewDto 다.
 *
 * @param orderItemId 후기를 쓴 주문 품목. 시드 후기면 null
 */
public record ReviewDto(
        long id,
        long productId,
        Long orderItemId,
        int rating,
        String content,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
