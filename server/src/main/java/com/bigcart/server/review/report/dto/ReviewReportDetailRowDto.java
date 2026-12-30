package com.bigcart.server.review.report.dto;

import com.bigcart.server.review.report.domain.ReviewReportReason;
import java.time.LocalDateTime;

/** 신고한 사람이 적은 설명 한 줄. 신고한 사람이 누구인지는 읽지 않는다. */
public record ReviewReportDetailRowDto(long reviewId, ReviewReportReason reason, String detail,
                                       LocalDateTime createdAt) {
}
