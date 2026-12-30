package com.bigcart.server.review.report.domain;

/**
 * 신고 한 건의 처리 상태. 이름은 review_report.status 의 CHECK 값과 같다.
 * 관리자가 후기를 지우면 그 후기의 신고 행은 후기와 함께 지워지므로 "삭제됨" 상태는 없다(지운 기록은 review_removal).
 */
public enum ReviewReportStatus {
    /** 관리자가 아직 보지 않았다. */
    OPEN,
    /** 관리자가 후기를 그대로 두기로 했다. 같은 사람이 같은 후기를 다시 신고할 수는 없다. */
    DISMISSED
}
