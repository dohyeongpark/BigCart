package com.bigcart.server.admin.config;

import com.bigcart.server.admin.service.AdminAuthService;
import com.bigcart.server.global.web.ResponseHeaderInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 관리자 세션 검사 등록. 회원권 사진도 /admin 아래 컨트롤러로만 내려주므로 /admin/** 만 지키면 된다.
 * 컨트롤러 매핑과 인터셉터는 같은 경로 비교를 쓰므로 주소를 ./ · // 로 바꿔 써도 검사를 건너뛰지 못한다.
 * 관리자 웹의 모든 응답(로그인 화면, 회원권 사진 포함)은 저장해 두지 못하게 하고 형식 추측도 막는다.
 */
@Configuration
public class AdminWebConfig implements WebMvcConfigurer {

    private final ObjectProvider<AdminAuthService> adminAuthService;

    public AdminWebConfig(ObjectProvider<AdminAuthService> adminAuthService) {
        this.adminAuthService = adminAuthService;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 세션 검사가 로그인 화면으로 돌려보내는 응답에도 헤더가 붙도록 먼저 등록한다.
        registry.addInterceptor(new ResponseHeaderInterceptor(ResponseHeaderInterceptor.NO_SNIFF_NO_STORE))
                .addPathPatterns("/admin", "/admin/**");
        registry.addInterceptor(new AdminSessionInterceptor(adminAuthService))
                .addPathPatterns("/admin/**")
                .excludePathPatterns("/admin/login");
    }
}
