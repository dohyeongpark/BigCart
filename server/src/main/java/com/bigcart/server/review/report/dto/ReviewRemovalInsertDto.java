package com.bigcart.server.review.report.dto;

import java.time.LocalDateTime;

/**
 * review_removal 에 넣을 한 행: 관리자가 지운 후기와 지운 사유.
 *
 * @param reportCount 지울 때 처리하지 않은 신고 수
 */
public record ReviewRemovalInsertDto(
        long reviewId,
        long productId,
        long userId,
        int rating,
        String content,
        LocalDateTime reviewCreatedAt,
        int reportCount,
        String reason,
        long removedBy) {
}
