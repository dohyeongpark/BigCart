package com.bigcart.server.membership.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class MembershipRevokeNoticeTest {

    @Test
    void 승인_취소_알림은_사유와_효력일을_담는다() {
        assertThat(MembershipServiceImpl.revokeNotice("다른 사람 카드예요", LocalDate.of(2027, 1, 6)))
                .isEqualTo("사유: 다른 사람 카드예요 · 1월 6일부터 새 주문을 받을 수 없어요. 그 전에 사진을 다시 낼 수 있어요.");
    }

    @Test
    void 사유가_가장_길고_날짜가_가장_길게_적혀도_알림_본문_255자를_넘지_않는다() {
        String longest = "가".repeat(MembershipServiceImpl.MAX_REASON_LENGTH);

        assertThat(MembershipServiceImpl.revokeNotice(longest, LocalDate.of(2027, 12, 31))).hasSizeLessThanOrEqualTo(255);
    }
}
