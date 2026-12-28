package com.bigcart.server.global.config;

import com.bigcart.server.global.auth.AuthUser;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.Arrays;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Swagger 설정. 화면 오른쪽 위 [Authorize] 에 로그인 응답의 accessToken 을 넣으면 인증 API 를 부를 수 있다. */
@Configuration
public class OpenApiConfig {

    private static final String BEARER = "bearerAuth";

    @Bean
    public OpenAPI openApi() {
        return new OpenAPI().components(new Components().addSecuritySchemes(BEARER,
                new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }

    /**
     * AuthUser 를 받는 API(LoginUserArgumentResolver 가 로그인을 요구하는 API)에 Bearer 인증을 표시한다.
     * 개발용 헤더가 켜진 환경(local)에서는 X-User-Id·X-User-Role 입력칸도 붙여 로그인 없이 부를 수 있게 한다.
     */
    @Bean
    public OperationCustomizer loginUserAuth(@Value("${bigcart.auth.dev-header-enabled:false}") boolean devHeaderEnabled) {
        return (operation, handlerMethod) -> {
            boolean needsLogin = Arrays.stream(handlerMethod.getMethodParameters())
                    .anyMatch(p -> AuthUser.class.equals(p.getParameterType()));
            if (!needsLogin) {
                return operation;
            }
            operation.addSecurityItem(new SecurityRequirement().addList(BEARER));
            if (devHeaderEnabled) {
                operation.addParametersItem(new HeaderParameter().name("X-User-Id").required(false)
                        .description("개발용: 토큰 대신 쓸 사용자 id (local 프로필에서만 동작)").schema(new StringSchema()));
                operation.addParametersItem(new HeaderParameter().name("X-User-Role").required(false)
                        .description("개발용: CUSTOMER / SHOPPER / ADMIN, 생략하면 CUSTOMER").schema(new StringSchema()));
            }
            return operation;
        };
    }
}
