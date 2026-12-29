package com.bigcart.server.membership.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 쇼퍼의 지금 회원권 상태를 정한다. Spring·DB 없이 단위 테스트한다.
 *
 * 입력은 두 행이다(둘 다 status 는 DB 가 만료·취소 효력까지 계산한 값).
 * - approval: 가장 최근에 승인된 행. 승인된 적이 없으면 null.
 * - latest: 가장 최근에 제출한 행. 제출한 적이 없으면 null.
 *
 * 규칙
 * - approval 이 유효(APPROVED)하면 지금 상태는 APPROVED 다. 그 뒤에 낸 갱신 제출이 심사 중이거나 반려됐어도 그대로다.
 * - 유효한 승인이 없으면 latest 의 상태가 지금 상태다(PENDING·REJECTED·EXPIRED·REVOKED).
 * - 새 사진은 심사 중이 아닐 때만 낼 수 있다. 승인이 유효한 동안에는 만료 renewalWindowDays 일 전부터,
 *   또는 승인 취소가 예정돼 있을 때 낼 수 있다.
 */
public record MembershipState(
        String status,
        String rejectReason,
        LocalDateTime submittedAt,
        LocalDateTime reviewedAt,
        LocalDate validUntil,
        boolean canSubmit,
        LocalDate renewableFrom,
        Renewal renewal,
        Revocation revocation) {

    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String EXPIRED = "EXPIRED";
    public static final String REVOKED = "REVOKED";

    /** 제출한 적이 없는 쇼퍼. */
    public static final MembershipState NOT_SUBMITTED =
            new MembershipState(null, null, null, null, null, true, null, null, null);

    /** 심사 행 하나에서 상태 계산에 쓰는 값. */
    public record Row(
            long id,
            String status,
            String rejectReason,
            LocalDateTime submittedAt,
            LocalDateTime reviewedAt,
            LocalDate validUntil,
            String revokeReason,
            LocalDateTime revokedAt,
            LocalDate revokeEffectiveOn) {

        boolean isValidApproval() {
            return APPROVED.equals(status);
        }
    }

    /** 승인이 유효한 동안 낸 갱신 제출. status 는 PENDING 또는 REJECTED. */
    public record Renewal(String status, String rejectReason, LocalDateTime submittedAt, LocalDateTime reviewedAt) {
    }

    /** 승인 취소. effectiveOn 부터 새 주문을 받을 수 없다. */
    public record Revocation(String reason, LocalDate effectiveOn, LocalDateTime revokedAt) {
    }

    /** 유효한 승인이 있는지. 새 주문을 보거나 수락할 수 있는 조건이다. */
    public boolean isApproved() {
        return APPROVED.equals(status);
    }

    public static MembershipState of(Row approval, Row latest, LocalDate today, int renewalWindowDays) {
        if (latest == null) {
            return NOT_SUBMITTED;
        }
        if (approval != null && approval.isValidApproval()) {
            return approved(approval, latest, today, renewalWindowDays);
        }
        boolean pending = PENDING.equals(latest.status());
        // 유효한 승인이 없을 때 latest 가 승인 행이면 만료됐거나 취소 효력이 생긴 것이다.
        Revocation revocation = REVOKED.equals(latest.status()) ? revocationOf(latest) : null;
        return new MembershipState(latest.status(), REJECTED.equals(latest.status()) ? latest.rejectReason() : null,
                latest.submittedAt(), latest.reviewedAt(), latest.validUntil(), !pending, null, null, revocation);
    }

    private static MembershipState approved(Row approval, Row latest, LocalDate today, int renewalWindowDays) {
        Renewal renewal = latest.id() > approval.id()
                ? new Renewal(latest.status(), REJECTED.equals(latest.status()) ? latest.rejectReason() : null,
                        latest.submittedAt(), latest.reviewedAt())
                : null;
        Revocation revocation = approval.revokeEffectiveOn() == null ? null : revocationOf(approval);
        // 만료일이 없는 승인(손으로 넣은 데이터)은 갱신할 날이 없다.
        LocalDate renewableFrom = approval.validUntil() == null
                ? null : approval.validUntil().minusDays(renewalWindowDays);
        boolean renewalPending = renewal != null && PENDING.equals(renewal.status());
        boolean inWindow = renewableFrom != null && !today.isBefore(renewableFrom);
        boolean canSubmit = !renewalPending && (inWindow || revocation != null);
        return new MembershipState(APPROVED, null, approval.submittedAt(), approval.reviewedAt(), approval.validUntil(),
                canSubmit, renewableFrom, renewal, revocation);
    }

    private static Revocation revocationOf(Row row) {
        return new Revocation(row.revokeReason(), row.revokeEffectiveOn(), row.revokedAt());
    }
}
