package com.bigcart.server.review.report.dto;

import com.bigcart.server.global.validation.PlainText;
import com.bigcart.server.review.report.domain.ReviewReportReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 후기 신고 요청. 앱 ReviewReportRequest 와 같은 모양이다.
 *
 * @param detail 한 줄 설명(200자까지). 사유가 OTHER 면 꼭 있어야 한다
 */
public record ReviewReportRequestDto(
        @Schema(description = "SPAM·ABUSE·PRIVACY·IRRELEVANT·FALSE_INFO·OTHER") @NotNull ReviewReportReason reason,
        @Size(max = ReviewReportReason.MAX_DETAIL_LENGTH) @PlainText String detail) {
}
