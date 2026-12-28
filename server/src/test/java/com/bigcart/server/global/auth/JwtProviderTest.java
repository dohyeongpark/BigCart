package com.bigcart.server.global.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.global.error.BusinessException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import org.junit.jupiter.api.Test;

class JwtProviderTest {

    static final String SECRET = "test-secret-test-secret-test-secret!!";
    static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");

    JwtProvider providerAt(Instant now, String secret) {
        return new JwtProvider(secret, Duration.ofHours(1), Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void 발급한_토큰에서_사용자_id_와_역할과_토큰_버전을_다시_읽는다() {
        JwtProvider provider = providerAt(NOW, SECRET);
        String token = provider.issue(3, Role.SHOPPER, 2);

        assertThat(provider.parse(token)).isEqualTo(new TokenClaims(new AuthUser(3, Role.SHOPPER), 2));
    }

    @Test
    void 토큰_버전이_없는_옛_토큰은_버전_0_으로_읽는다() throws Exception {
        // 토큰 버전을 넣기 전에 발급한 토큰과 같은 모양(sub, role, iat, exp)
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject("3")
                .claim("role", "CUSTOMER")
                .issueTime(Date.from(NOW))
                .expirationTime(Date.from(NOW.plus(Duration.ofHours(1))))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(SECRET.getBytes(StandardCharsets.UTF_8)));

        assertThat(providerAt(NOW, SECRET).parse(jwt.serialize()))
                .isEqualTo(new TokenClaims(new AuthUser(3, Role.CUSTOMER), 0));
    }

    @Test
    void 만료된_토큰이나_다른_키로_서명한_토큰은_거부한다() {
        String token = providerAt(NOW, SECRET).issue(3, Role.CUSTOMER, 0);

        assertThatThrownBy(() -> providerAt(NOW.plus(Duration.ofHours(2)), SECRET).parse(token))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> providerAt(NOW, SECRET + "다른키").parse(token))
                .isInstanceOf(BusinessException.class);
    }
}
