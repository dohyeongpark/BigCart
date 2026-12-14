package com.ssafy.bigcart.server.admin.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 관리자 세션 검사 등록. 인터셉터는 정적 파일(/uploads 리소스 핸들러)에도 걸리므로,
 * 회원권 사진 폴더는 공통 WebMvcConfig 를 고치지 않고도 관리자만 볼 수 있다.
 */
@Configuration
public class AdminWebConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AdminSessionInterceptor())
                .addPathPatterns("/admin/**", "/uploads/membership/**")
                .excludePathPatterns("/admin/login");
    }
}
