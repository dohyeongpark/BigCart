package com.bigcart.server.membership.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class MembershipStateTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 29);
    static final int WINDOW = 30;
    static final LocalDateTime AT = LocalDateTime.of(2026, 1, 1, 10, 0);

    @Test
    void 제출한_적이_없으면_상태가_없고_사진을_낼_수_있다() {
        MembershipState state = MembershipState.of(null, null, TODAY, WINDOW);

        assertThat(state.status()).isNull();
        assertThat(state.canSubmit()).isTrue();
        assertThat(state.isApproved()).isFalse();
    }

    @Test
    void 처음_심사_중이면_PENDING이고_다시_낼_수_없다() {
        MembershipState state = MembershipState.of(null, row(1, "PENDING"), TODAY, WINDOW);

        assertThat(state.status()).isEqualTo("PENDING");
        assertThat(state.canSubmit()).isFalse();
        assertThat(state.renewal()).isNull();
    }

    @Test
    void 반려되면_사유가_보이고_다시_낼_수_있다() {
        MembershipState state = MembershipState.of(null, rejected(1, "사진이 흐려요"), TODAY, WINDOW);

        assertThat(state.status()).isEqualTo("REJECTED");
        assertThat(state.rejectReason()).isEqualTo("사진이 흐려요");
        assertThat(state.canSubmit()).isTrue();
    }

    @Test
    void 승인이_유효하고_만료가_멀면_APPROVED이고_아직_갱신할_수_없다() {
        MembershipState.Row approval = approved(1, TODAY.plusDays(31));

        MembershipState state = MembershipState.of(approval, approval, TODAY, WINDOW);

        assertThat(state.status()).isEqualTo("APPROVED");
        assertThat(state.isApproved()).isTrue();
        assertThat(state.validUntil()).isEqualTo(TODAY.plusDays(31));
        assertThat(state.renewableFrom()).isEqualTo(TODAY.plusDays(1));
        assertThat(state.canSubmit()).isFalse();
        assertThat(state.renewal()).isNull();
        assertThat(state.revocation()).isNull();
    }

    @Test
    void 만료_30일_전_되는_날부터_갱신_사진을_낼_수_있다() {
        MembershipState.Row approval = approved(1, TODAY.plusDays(30));

        MembershipState state = MembershipState.of(approval, approval, TODAY, WINDOW);

        assertThat(state.renewableFrom()).isEqualTo(TODAY);
        assertThat(state.canSubmit()).isTrue();
    }

    @Test
    void 갱신_심사_중에도_기존_승인은_유효하고_또_낼_수는_없다() {
        MembershipState.Row approval = approved(1, TODAY.plusDays(10));

        MembershipState state = MembershipState.of(approval, row(2, "PENDING"), TODAY, WINDOW);

        assertThat(state.status()).isEqualTo("APPROVED");
        assertThat(state.validUntil()).isEqualTo(TODAY.plusDays(10));
        assertThat(state.renewal().status()).isEqualTo("PENDING");
        assertThat(state.canSubmit()).isFalse();
    }

    @Test
    void 갱신이_반려돼도_기존_승인은_유효하고_사유를_보고_다시_낼_수_있다() {
        MembershipState.Row approval = approved(1, TODAY.plusDays(10));

        MembershipState state = MembershipState.of(approval, rejected(2, "글자가 안 보여요"), TODAY, WINDOW);

        assertThat(state.status()).isEqualTo("APPROVED");
        assertThat(state.rejectReason()).isNull();
        assertThat(state.renewal().status()).isEqualTo("REJECTED");
        assertThat(state.renewal().rejectReason()).isEqualTo("글자가 안 보여요");
        assertThat(state.canSubmit()).isTrue();
    }

    @Test
    void 만료일이_없는_승인은_갱신할_날이_없다() {
        MembershipState.Row approval = approved(1, null);

        MembershipState state = MembershipState.of(approval, approval, TODAY, WINDOW);

        assertThat(state.status()).isEqualTo("APPROVED");
        assertThat(state.renewableFrom()).isNull();
        assertThat(state.canSubmit()).isFalse();
    }

    @Test
    void 승인_취소가_예정이면_아직_APPROVED이고_만료가_멀어도_사진을_다시_낼_수_있다() {
        MembershipState.Row approval = revoked(1, "APPROVED", TODAY.plusDays(200), TODAY.plusDays(8));

        MembershipState state = MembershipState.of(approval, approval, TODAY, WINDOW);

        assertThat(state.status()).isEqualTo("APPROVED");
        assertThat(state.isApproved()).isTrue();
        assertThat(state.revocation().reason()).isEqualTo("취소 사유");
        assertThat(state.revocation().effectiveOn()).isEqualTo(TODAY.plusDays(8));
        assertThat(state.canSubmit()).isTrue();
    }

    @Test
    void 승인_취소_예정에_다시_낸_사진이_심사_중이면_또_낼_수는_없다() {
        MembershipState.Row approval = revoked(1, "APPROVED", TODAY.plusDays(200), TODAY.plusDays(8));

        MembershipState state = MembershipState.of(approval, row(2, "PENDING"), TODAY, WINDOW);

        assertThat(state.status()).isEqualTo("APPROVED");
        assertThat(state.revocation()).isNotNull();
        assertThat(state.renewal().status()).isEqualTo("PENDING");
        assertThat(state.canSubmit()).isFalse();
    }

    @Test
    void 승인_취소의_효력이_생기면_REVOKED이고_사유가_보이고_다시_낼_수_있다() {
        MembershipState.Row approval = revoked(1, "REVOKED", TODAY.plusDays(200), TODAY);

        MembershipState state = MembershipState.of(approval, approval, TODAY, WINDOW);

        assertThat(state.status()).isEqualTo("REVOKED");
        assertThat(state.isApproved()).isFalse();
        assertThat(state.revocation().reason()).isEqualTo("취소 사유");
        assertThat(state.revocation().effectiveOn()).isEqualTo(TODAY);
        assertThat(state.canSubmit()).isTrue();
        assertThat(state.renewableFrom()).isNull();
    }

    @Test
    void 만료되면_EXPIRED이고_만료일이_보이고_다시_낼_수_있다() {
        MembershipState.Row approval = new MembershipState.Row(1, "EXPIRED", null, AT, AT, TODAY.minusDays(1),
                null, null, null);

        MembershipState state = MembershipState.of(approval, approval, TODAY, WINDOW);

        assertThat(state.status()).isEqualTo("EXPIRED");
        assertThat(state.validUntil()).isEqualTo(TODAY.minusDays(1));
        assertThat(state.canSubmit()).isTrue();
        assertThat(state.revocation()).isNull();
    }

    @Test
    void 승인이_끝난_뒤에_낸_사진은_갱신이_아니라_새_심사다() {
        MembershipState.Row expired = new MembershipState.Row(1, "EXPIRED", null, AT, AT, TODAY.minusDays(1),
                null, null, null);
        MembershipState.Row revokedRow = revoked(1, "REVOKED", TODAY.plusDays(200), TODAY.minusDays(1));

        MembershipState afterExpiry = MembershipState.of(expired, row(2, "PENDING"), TODAY, WINDOW);
        MembershipState afterRevoke = MembershipState.of(revokedRow, rejected(2, "다른 사람 카드예요"), TODAY, WINDOW);

        assertThat(afterExpiry.status()).isEqualTo("PENDING");
        assertThat(afterExpiry.renewal()).isNull();
        assertThat(afterExpiry.canSubmit()).isFalse();
        assertThat(afterRevoke.status()).isEqualTo("REJECTED");
        assertThat(afterRevoke.rejectReason()).isEqualTo("다른 사람 카드예요");
        assertThat(afterRevoke.revocation()).isNull();
        assertThat(afterRevoke.canSubmit()).isTrue();
    }

    private static MembershipState.Row row(long id, String status) {
        return new MembershipState.Row(id, status, null, AT, null, null, null, null, null);
    }

    private static MembershipState.Row rejected(long id, String reason) {
        return new MembershipState.Row(id, "REJECTED", reason, AT, AT, null, null, null, null);
    }

    private static MembershipState.Row approved(long id, LocalDate validUntil) {
        return new MembershipState.Row(id, "APPROVED", null, AT, AT, validUntil, null, null, null);
    }

    private static MembershipState.Row revoked(long id, String status, LocalDate validUntil, LocalDate effectiveOn) {
        return new MembershipState.Row(id, status, null, AT, AT, validUntil, "취소 사유", AT, effectiveOn);
    }
}
