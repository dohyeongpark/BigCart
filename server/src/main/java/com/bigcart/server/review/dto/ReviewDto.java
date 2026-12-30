package com.bigcart.server.review.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 작성·수정한 내 후기. 목록에서 보이는 모양(작성자 닉네임 또는 가린 이름)은 ProductReviewDto 다.
 *
 * @param orderItemId   후기를 쓴 주문 품목. 시드 후기면 null
 * @param editableUntil 고칠 수 있는 마지막 날(한국 날짜). 지우기는 기한이 없다
 * @param editable      지금 고칠 수 있는지. 앱은 날짜를 계산하지 않고 이 값으로 수정 버튼을 숨긴다
 */
public record ReviewDto(
        long id,
        long productId,
        Long orderItemId,
        int rating,
        String content,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDate editableUntil,
        boolean editable) {
}
