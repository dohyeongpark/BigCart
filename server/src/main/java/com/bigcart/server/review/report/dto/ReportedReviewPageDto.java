package com.bigcart.server.review.report.dto;

import java.util.List;

/**
 * 관리자 웹 "신고된 후기" 목록의 한 쪽.
 *
 * @param page    1부터 세는 쪽 번호
 * @param hasNext 다음 쪽이 있는지
 */
public record ReportedReviewPageDto(List<ReportedReviewDto> rows, int page, boolean hasNext) {

    public boolean hasPrevious() {
        return page > 1;
    }
}
