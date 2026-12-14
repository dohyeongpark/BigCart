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
 * TODO(SCRUM-26): JWT 가 생기면 Authorization: Bearer 토큰에서 id·role 을 읽도록 바꾼다.
 * 그 전까지는 개발용 헤더(X-User-Id, X-User-Role)로 사용자를 정한다.
 * 개발용 헤더는 bigcart.auth.dev-header-enabled=true 일 때만 받는다(local 프로필·테스트).
 * 운영(master 자동 배포)에서는 꺼져 있어 인증이 필요한 API 는 모두 401 이 된다.
 */
@Component
public class LoginUserArgumentResolver implements HandlerMethodArgumentResolver {

    static final String USER_ID_HEADER = "X-User-Id";
    static final String USER_ROLE_HEADER = "X-User-Role";

    private final boolean devHeaderEnabled;

    public LoginUserArgumentResolver(@Value("${bigcart.auth.dev-header-enabled:false}") boolean devHeaderEnabled) {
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
        if (!devHeaderEnabled) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return fromDevHeaders(webRequest.getHeader(USER_ID_HEADER), webRequest.getHeader(USER_ROLE_HEADER));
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
