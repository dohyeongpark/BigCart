package com.bigcart.server.membership.dto;

import com.bigcart.server.membership.domain.MembershipState;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 쇼퍼의 지금 회원권 상태. 앱 "인증 대기 중"·반려 사유·만료·갱신·승인 취소 안내 화면용.
 *
 * @param status        PENDING / APPROVED / REJECTED / EXPIRED(유효 기간이 지남) / REVOKED(승인 취소의 효력이 생김).
 *                      아직 제출하지 않았으면 null. 유효한 승인이 있으면 갱신 심사 중이어도 APPROVED 다
 * @param rejectReason  반려 사유. 반려가 아니면 null
 * @param validUntil    승인이 유효한 마지막 날. APPROVED·EXPIRED·REVOKED 가 아니면 null
 * @param canSubmit     지금 새 사진을 낼 수 있는지
 * @param renewableFrom 이 날부터 갱신 사진을 낼 수 있다. APPROVED 가 아니면 null
 * @param renewal       승인이 유효한 동안 낸 갱신 제출(심사 중·반려). 없으면 null
 * @param revocation    승인 취소. 예정이면 status 는 APPROVED, 효력이 생겼으면 REVOKED. 없으면 null
 */
public record MembershipStatusDto(
        String status,
        String rejectReason,
        LocalDateTime submittedAt,
        LocalDateTime reviewedAt,
        LocalDate validUntil,
        boolean canSubmit,
        LocalDate renewableFrom,
        RenewalDto renewal,
        RevocationDto revocation) {

    /** @param status PENDING 또는 REJECTED */
    public record RenewalDto(String status, String rejectReason, LocalDateTime submittedAt, LocalDateTime reviewedAt) {
    }

    /** @param effectiveOn 이날부터 새 주문을 받을 수 없다 */
    public record RevocationDto(String reason, LocalDate effectiveOn, LocalDateTime revokedAt) {
    }

    public static MembershipStatusDto from(MembershipState state) {
        MembershipState.Renewal renewal = state.renewal();
        MembershipState.Revocation revocation = state.revocation();
        return new MembershipStatusDto(state.status(), state.rejectReason(), state.submittedAt(), state.reviewedAt(),
                state.validUntil(), state.canSubmit(), state.renewableFrom(),
                renewal == null ? null : new RenewalDto(renewal.status(), renewal.rejectReason(),
                        renewal.submittedAt(), renewal.reviewedAt()),
                revocation == null ? null : new RevocationDto(revocation.reason(), revocation.effectiveOn(),
                        revocation.revokedAt()));
    }
}
