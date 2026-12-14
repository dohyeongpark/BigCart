package com.ssafy.bigcart.server.membership.dto;

import java.time.LocalDateTime;

/**
 * 쇼퍼의 최근 회원권 심사 상태. 앱 "인증 대기 중"·반려 사유 화면용.
 *
 * @param status       PENDING / APPROVED / REJECTED. 아직 제출하지 않았으면 null
 * @param rejectReason 반려 사유. 반려가 아니면 null
 */
public record MembershipStatusDto(
        String status,
        String rejectReason,
        LocalDateTime submittedAt,
        LocalDateTime reviewedAt) {

    public static final MembershipStatusDto NOT_SUBMITTED = new MembershipStatusDto(null, null, null, null);

    public static MembershipStatusDto from(MembershipRowDto row) {
        return new MembershipStatusDto(row.getStatus(), row.getRejectReason(), row.getSubmittedAt(), row.getReviewedAt());
    }
}
