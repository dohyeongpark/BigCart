package com.ssafy.bigcart.server.global.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.bigcart.server.global.error.BusinessException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class JwtProviderTest {

    static final String SECRET = "test-secret-test-secret-test-secret!!";
    static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");

    JwtProvider providerAt(Instant now, String secret) {
        return new JwtProvider(secret, Duration.ofHours(1), Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void 발급한_토큰에서_사용자_id_와_역할을_다시_읽는다() {
        JwtProvider provider = providerAt(NOW, SECRET);
        String token = provider.issue(3, Role.SHOPPER);

        assertThat(provider.parse(token)).isEqualTo(new AuthUser(3, Role.SHOPPER));
    }

    @Test
    void 만료된_토큰이나_다른_키로_서명한_토큰은_거부한다() {
        String token = providerAt(NOW, SECRET).issue(3, Role.CUSTOMER);

        assertThatThrownBy(() -> providerAt(NOW.plus(Duration.ofHours(2)), SECRET).parse(token))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> providerAt(NOW, SECRET + "다른키").parse(token))
                .isInstanceOf(BusinessException.class);
    }
}
