package com.bigcart.server.review.report.dto;

import com.bigcart.server.review.report.domain.ReviewReportReason;

/** 후기 하나의 처리하지 않은 신고를 사유별로 센 한 행. */
public record ReviewReportReasonCountRowDto(long reviewId, ReviewReportReason reason, int count) {
}
