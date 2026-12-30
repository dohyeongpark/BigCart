package com.bigcart.server.review.report.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.review.report.dto.ReportedReviewPageDto;
import com.bigcart.server.review.report.dto.ReviewReportRequestDto;

/**
 * 후기 신고와 관리자 처리. 신고해도 후기는 그대로 보이고, 관리자가 목록에서 보고 지우거나 신고를 기각한다.
 * 신고한 사람이 누구인지는 어떤 응답에도 내보내지 않는다.
 */
public interface ReviewReportService {

    /**
     * 로그인한 회원이 후기를 신고한다. 한 사람이 같은 후기를 한 번만 신고할 수 있다.
     * 없는 후기면 NOT_FOUND, 내 후기면 REVIEW_REPORT_OWN, 이미 신고했으면 REVIEW_ALREADY_REPORTED,
     * 최근 24시간 신고 수가 상한(bigcart.review.report-daily-limit)에 닿았으면 REVIEW_REPORT_LIMIT_EXCEEDED,
     * 사유가 OTHER 인데 설명이 없으면 INVALID_INPUT.
     */
    void report(AuthUser user, long reviewId, ReviewReportRequestDto request);

    /** 관리자 웹: 처리하지 않은 신고가 있는 후기 목록의 한 쪽(page 는 1부터, 20건씩). */
    ReportedReviewPageDto getReported(int page);

    /** 관리자 웹: 처리하지 않은 신고가 있는 후기 수. */
    int countReported();

    /** 관리자 웹: 후기는 두고 그 후기의 처리하지 않은 신고를 닫는다. 닫을 신고가 없으면 false. */
    boolean dismiss(long reviewId, long adminId);

    /**
     * 관리자 웹: 후기를 지운다(사유 필수, 한 줄 1~200자). 상품 평점·후기 수를 다시 계산하고,
     * 지운 후기와 사유를 review_removal 에 남기고, 작성자에게 알림을 보낸다(탈퇴한 회원에게는 보내지 않는다).
     * 그 후기의 신고는 후기와 함께 지워진다. 이미 없는 후기면 false, 사유가 맞지 않으면 INVALID_INPUT.
     */
    boolean remove(long reviewId, long adminId, String reason);
}
