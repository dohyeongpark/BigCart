package com.bigcart.server.review.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * review 한 행. 작성자(userId)로 본인 후기인지 본 뒤 응답에서는 뺀다.
 *
 * @param windowBaseAt 수정 기한을 세는 기준 시각. 그 품목이 든 주문의 완료 시각이고, 완료 시각이 없는 옛 주문은 주문한 시각,
 *                     주문 품목이 없는 시드 후기는 후기를 쓴 시각이다
 */
public record ReviewRowDto(
        long id,
        long userId,
        long productId,
        Long orderItemId,
        int rating,
        String content,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDateTime windowBaseAt) {

    public ReviewDto toDto(LocalDate editableUntil, boolean editable) {
        return new ReviewDto(id, productId, orderItemId, rating, content, createdAt, updatedAt, editableUntil, editable);
    }
}
