package com.ssafy.bigcart.server.admin.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 관리자 세션 검사 등록. 회원권 사진도 /admin 아래 컨트롤러로만 내려주므로 /admin/** 만 지키면 된다.
 * 컨트롤러 매핑과 인터셉터는 같은 경로 비교를 쓰므로 주소를 ./ · // 로 바꿔 써도 검사를 건너뛰지 못한다.
 */
@Configuration
public class AdminWebConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AdminSessionInterceptor())
                .addPathPatterns("/admin/**")
                .excludePathPatterns("/admin/login");
    }
}
