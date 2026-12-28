package com.bigcart.server.global.auth;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * 컨트롤러의 AuthUser 파라미터를 채운다. @LoginUser 를 빠뜨려도 AuthUser 타입이면 여기서 처리한다.
 * 애너테이션이 있을 때만 처리하면, 빠뜨린 파라미터를 Spring 이 요청 파라미터(?id=1&role=ADMIN)로 채워
 * 로그인 없이 남의 계정이 된다.
 *
 * 1. Authorization: Bearer {JWT} 가 있으면 토큰으로 사용자를 정한다(앱이 쓰는 방식).
 *    토큰 버전이 회원의 지금 버전과 다르면(발급한 뒤 비밀번호를 바꿈) 받지 않는다. 그래서 토큰 요청마다 users 를 한 번 읽는다.
 * 2. 토큰이 없고 bigcart.auth.dev-header-enabled=true 이면 개발용 헤더(X-User-Id, X-User-Role)를 읽는다.
 *    로컬 Swagger 와 테스트에서 로그인 없이 API 를 부르기 위한 것이고, 운영에서는 꺼져 있다.
 * 3. 둘 다 없으면 UNAUTHORIZED(401).
 */
@Component
public class LoginUserArgumentResolver implements HandlerMethodArgumentResolver {

    static final String USER_ID_HEADER = "X-User-Id";
    static final String USER_ROLE_HEADER = "X-User-Role";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final Logger log = LoggerFactory.getLogger(LoginUserArgumentResolver.class);

    private final JwtProvider jwtProvider;
    private final TokenVersionReader tokenVersionReader;
    private final boolean devHeaderEnabled;

    public LoginUserArgumentResolver(JwtProvider jwtProvider, TokenVersionReader tokenVersionReader,
                                     @Value("${bigcart.auth.dev-header-enabled:false}") boolean devHeaderEnabled) {
        this.jwtProvider = jwtProvider;
        this.tokenVersionReader = tokenVersionReader;
        this.devHeaderEnabled = devHeaderEnabled;
        if (devHeaderEnabled) {
            log.warn("bigcart.auth.dev-header-enabled=true: 토큰 없이 X-User-Id 헤더만으로 아무 회원으로나 로그인돼요. "
                    + "로컬·테스트에서만 켜고 운영에서 이 줄이 보이면 바로 꺼야 해요.");
        }
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return AuthUser.class.equals(parameter.getParameterType());
    }

    @Override
    public AuthUser resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                    NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        String authorization = webRequest.getHeader("Authorization");
        if (authorization != null && authorization.startsWith(BEARER_PREFIX)) {
            return fromToken(authorization.substring(BEARER_PREFIX.length()).trim());
        }
        if (devHeaderEnabled) {
            return fromDevHeaders(webRequest.getHeader(USER_ID_HEADER), webRequest.getHeader(USER_ROLE_HEADER));
        }
        throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }

    /** 탈퇴 등으로 회원이 없거나, 토큰을 발급한 뒤 비밀번호를 바꿨으면 로그인하지 않은 것으로 본다. */
    private AuthUser fromToken(String token) {
        TokenClaims claims = jwtProvider.parse(token);
        Integer currentVersion = tokenVersionReader.currentTokenVersion(claims.user().id());
        if (currentVersion == null || currentVersion != claims.tokenVersion()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return claims.user();
    }

    /** 역할 헤더가 없으면 고객으로 본다. 값이 잘못되면 로그인하지 않은 것으로 본다. */
    private AuthUser fromDevHeaders(String idHeader, String roleHeader) {
        if (idHeader == null || idHeader.isBlank()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        try {
            long id = Long.parseLong(idHeader.trim());
            Role role = roleHeader == null || roleHeader.isBlank()
                    ? Role.CUSTOMER
                    : Role.valueOf(roleHeader.trim().toUpperCase());
            return new AuthUser(id, role);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }
}
