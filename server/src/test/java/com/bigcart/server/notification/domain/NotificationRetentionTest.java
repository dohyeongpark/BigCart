package com.bigcart.server.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class NotificationRetentionTest {

    @Test
    void 보관_기간만큼_거슬러_올라간_시각보다_먼저_만든_알림이_지울_대상이다() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 4, 45);

        LocalDateTime deleteBefore = NotificationRetention.deleteBefore(now, 90);

        assertThat(deleteBefore).isEqualTo(LocalDateTime.of(2026, 10, 1, 4, 45));
        // 딱 90일 전에 만든 알림은 남고, 그보다 1초라도 먼저 만든 알림은 지운다
        assertThat(LocalDateTime.of(2026, 10, 1, 4, 45).isBefore(deleteBefore)).isFalse();
        assertThat(LocalDateTime.of(2026, 10, 1, 4, 44, 59).isBefore(deleteBefore)).isTrue();
    }

    @Test
    void 보관_기간이_1일보다_짧으면_받지_않는다() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 4, 45);

        assertThat(NotificationRetention.deleteBefore(now, 1)).isEqualTo(LocalDateTime.of(2026, 12, 29, 4, 45));
        assertThatThrownBy(() -> NotificationRetention.deleteBefore(now, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NotificationRetention.deleteBefore(now, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
