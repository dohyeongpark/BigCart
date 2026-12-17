package com.ssafy.bigcart.server.membership.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 쇼퍼의 현재 회원권 상태(가장 최근 제출 기준). 앱 "인증 대기 중"·반려 사유·만료 화면용.
 *
 * @param status       PENDING / APPROVED / REJECTED / EXPIRED(승인 뒤 1년이 지남). 아직 제출하지 않았으면 null
 * @param rejectReason 반려 사유. 반려가 아니면 null
 * @param validUntil   승인이 유효한 마지막 날(승인일 + 1년). APPROVED·EXPIRED 가 아니면 null
 */
public record MembershipStatusDto(
        String status,
        String rejectReason,
        LocalDateTime submittedAt,
        LocalDateTime reviewedAt,
        LocalDate validUntil) {

    public static final MembershipStatusDto NOT_SUBMITTED = new MembershipStatusDto(null, null, null, null, null);

    public static MembershipStatusDto from(MembershipRowDto row) {
        return new MembershipStatusDto(row.getStatus(), row.getRejectReason(), row.getSubmittedAt(),
                row.getReviewedAt(), row.getValidUntil());
    }
}
