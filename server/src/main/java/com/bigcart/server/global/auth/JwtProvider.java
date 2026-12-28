package com.bigcart.server.global.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 로그인 토큰(JWT, HS256)을 발급하고 검증한다. 토큰에는 사용자 id(sub), 역할(role), 토큰 버전(ver)만 담는다.
 * 토큰 버전은 발급할 때의 users.token_version 이다. 비밀번호를 바꾸면 DB 값이 올라가서
 * LoginUserArgumentResolver 가 그 전에 발급한 토큰을 받지 않는다.
 *
 * 비밀 키는 bigcart.jwt.secret(운영은 환경 변수 BIGCART_JWT_SECRET)이고 32바이트 이상이어야 한다.
 * 값이 없으면 로컬·테스트용으로 실행할 때마다 임의 키를 만든다(재시작하면 기존 토큰은 무효).
 * 운영 compose 는 BIGCART_JWT_SECRET 이 없으면 아예 뜨지 않게 막는다.
 */
@Component
public class JwtProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtProvider.class);
    private static final String ROLE_CLAIM = "role";
    private static final String TOKEN_VERSION_CLAIM = "ver";
    private static final int MIN_SECRET_BYTES = 32;

    private final byte[] secret;
    private final Duration expiration;
    private final Clock clock;

    @Autowired
    public JwtProvider(@Value("${bigcart.jwt.secret:}") String secret,
                       @Value("${bigcart.jwt.expiration:P7D}") Duration expiration) {
        this(secret, expiration, Clock.systemUTC());
    }

    JwtProvider(String secret, Duration expiration, Clock clock) {
        this.secret = resolveSecret(secret);
        this.expiration = expiration;
        this.clock = clock;
    }

    /** 로그인에 성공한 사용자의 토큰을 만든다. */
    public String issue(long userId, Role role, int tokenVersion) {
        Instant now = clock.instant();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(Long.toString(userId))
                .claim(ROLE_CLAIM, role.name())
                .claim(TOKEN_VERSION_CLAIM, tokenVersion)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(expiration)))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        try {
            jwt.sign(new MACSigner(secret));
        } catch (JOSEException e) {
            throw new IllegalStateException("JWT 서명에 실패했어요", e);
        }
        return jwt.serialize();
    }

    /**
     * 토큰을 검증해 로그인 사용자와 토큰 버전을 돌려준다. 서명이 틀리거나, 만료됐거나, 형식이 잘못되면 UNAUTHORIZED.
     * 토큰 버전이 없는 토큰(이 값을 넣기 전에 발급한 것)은 0 으로 본다.
     */
    public TokenClaims parse(String token) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm()) || !jwt.verify(new MACVerifier(secret))) {
                throw unauthorized();
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            Date expiresAt = claims.getExpirationTime();
            if (expiresAt == null || !expiresAt.toInstant().isAfter(clock.instant())) {
                throw unauthorized();
            }
            long userId = Long.parseLong(claims.getSubject());
            Role role = Role.valueOf(claims.getStringClaim(ROLE_CLAIM));
            Integer tokenVersion = claims.getIntegerClaim(TOKEN_VERSION_CLAIM);
            return new TokenClaims(new AuthUser(userId, role), tokenVersion == null ? 0 : tokenVersion);
        } catch (ParseException | JOSEException | IllegalArgumentException | NullPointerException e) {
            throw unauthorized();
        }
    }

    private static BusinessException unauthorized() {
        return new BusinessException(ErrorCode.UNAUTHORIZED);
    }

    private static byte[] resolveSecret(String configured) {
        if (configured == null || configured.isBlank()) {
            log.warn("bigcart.jwt.secret 이 없어 임의 키를 만들었어요. 서버를 다시 켜면 기존 로그인 토큰은 무효가 돼요.");
            byte[] random = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(random);
            return random;
        }
        byte[] bytes = configured.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("bigcart.jwt.secret 은 32바이트 이상이어야 해요");
        }
        return bytes;
    }
}
