package com.ssafy.bigcart.server.global.config;

import com.ssafy.bigcart.server.global.auth.LoginUser;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import java.util.Arrays;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Swagger 설정. */
@Configuration
public class OpenApiConfig {

    /**
     * @LoginUser 를 받는 API 에 개발용 인증 헤더 입력칸을 붙인다.
     * TODO(SCRUM-26): JWT 가 생기면 Bearer 인증 입력으로 바꾼다.
     */
    @Bean
    public OperationCustomizer devAuthHeaders() {
        return (operation, handlerMethod) -> {
            boolean needsLogin = Arrays.stream(handlerMethod.getMethodParameters())
                    .anyMatch(p -> p.hasParameterAnnotation(LoginUser.class));
            if (needsLogin) {
                operation.addParametersItem(new HeaderParameter().name("X-User-Id").required(true)
                        .description("개발용: 로그인 사용자 id (local 프로필에서만 동작)").schema(new StringSchema()));
                operation.addParametersItem(new HeaderParameter().name("X-User-Role").required(false)
                        .description("개발용: CUSTOMER / SHOPPER / ADMIN, 생략하면 CUSTOMER").schema(new StringSchema()));
            }
            return operation;
        };
    }
}
