package com.ssafy.bigcart.server.global.auth;

import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * @LoginUser AuthUser 파라미터를 채운다.
 *
 * 1. Authorization: Bearer {JWT} 가 있으면 토큰으로 사용자를 정한다(앱이 쓰는 방식).
 * 2. 토큰이 없고 bigcart.auth.dev-header-enabled=true 이면 개발용 헤더(X-User-Id, X-User-Role)를 읽는다.
 *    로컬 Swagger 와 테스트에서 로그인 없이 API 를 부르기 위한 것이고, 운영에서는 꺼져 있다.
 * 3. 둘 다 없으면 UNAUTHORIZED(401).
 */
@Component
public class LoginUserArgumentResolver implements HandlerMethodArgumentResolver {

    static final String USER_ID_HEADER = "X-User-Id";
    static final String USER_ROLE_HEADER = "X-User-Role";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtProvider jwtProvider;
    private final boolean devHeaderEnabled;

    public LoginUserArgumentResolver(JwtProvider jwtProvider,
                                     @Value("${bigcart.auth.dev-header-enabled:false}") boolean devHeaderEnabled) {
        this.jwtProvider = jwtProvider;
        this.devHeaderEnabled = devHeaderEnabled;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(LoginUser.class)
                && AuthUser.class.equals(parameter.getParameterType());
    }

    @Override
    public AuthUser resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                    NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        String authorization = webRequest.getHeader("Authorization");
        if (authorization != null && authorization.startsWith(BEARER_PREFIX)) {
            return jwtProvider.parse(authorization.substring(BEARER_PREFIX.length()).trim());
        }
        if (devHeaderEnabled) {
            return fromDevHeaders(webRequest.getHeader(USER_ID_HEADER), webRequest.getHeader(USER_ROLE_HEADER));
        }
        throw new BusinessException(ErrorCode.UNAUTHORIZED);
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
