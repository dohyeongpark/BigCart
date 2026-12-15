package com.ssafy.bigcart.server.review.dto;

import java.time.LocalDateTime;

/** review 한 행. 작성자(userId)로 본인 후기인지 본 뒤 응답에서는 뺀다. */
public record ReviewRowDto(
        long id,
        long userId,
        long productId,
        Long orderItemId,
        int rating,
        String content,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public ReviewDto toDto() {
        return new ReviewDto(id, productId, orderItemId, rating, content, createdAt, updatedAt);
    }
}
