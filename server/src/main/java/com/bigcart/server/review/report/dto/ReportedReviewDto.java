package com.bigcart.server.review.report.dto;

import java.util.List;

/**
 * 관리자 웹 "신고된 후기" 목록의 한 줄.
 *
 * @param reasonSummary 사유별 신고 수. 예: "광고·도배 3 · 욕설·비방 1"
 * @param details       신고한 사람이 적은 설명(최근 것부터 몇 개만)
 */
public record ReportedReviewDto(ReportedReviewRowDto review, String reasonSummary,
                                List<ReviewReportDetailRowDto> details) {
}
