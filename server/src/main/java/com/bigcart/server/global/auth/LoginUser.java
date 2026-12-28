package com.bigcart.server.global.auth;

import io.swagger.v3.oas.annotations.Parameter;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 컨트롤러 메서드의 AuthUser 파라미터에 붙여 로그인 사용자를 받는다.
 * 로그인하지 않은 요청이면 UNAUTHORIZED(401) 가 된다.
 * 빠뜨려도 AuthUser 파라미터는 로그인 사용자로만 채워지지만(LoginUserArgumentResolver), Swagger 에서 숨기려면 붙여야 한다.
 * Swagger 에는 파라미터로 보이지 않고, 대신 OpenApiConfig 가 인증 헤더 입력칸을 붙인다.
 */
@Parameter(hidden = true)
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface LoginUser {
}
