package com.ssafy.bigcart.server.global.config;

import com.ssafy.bigcart.server.global.auth.LoginUserArgumentResolver;
import java.nio.file.Path;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** @LoginUser 해석기를 등록하고, 업로드 파일을 /uploads/** 로 내려준다. */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final LoginUserArgumentResolver loginUserArgumentResolver;
    private final String uploadDir;

    public WebMvcConfig(LoginUserArgumentResolver loginUserArgumentResolver,
                        @Value("${bigcart.upload-dir:uploads}") String uploadDir) {
        this.loginUserArgumentResolver = loginUserArgumentResolver;
        this.uploadDir = uploadDir;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(loginUserArgumentResolver);
    }

    /**
     * 저장한 파일 경로(/uploads/door/파일명 등)를 그대로 열 수 있게 한다.
     * 파일 이름에 UUID 가 들어가 추측하기 어렵지만 인증 없이 열린다.
     * 회원권 사진(/uploads/membership/**)은 admin/config/AdminWebConfig 의 인터셉터가 관리자 세션에서만 열어 준다(SCRUM-37).
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = Path.of(uploadDir).toAbsolutePath().normalize().toUri().toString();
        if (!location.endsWith("/")) {
            location += "/";
        }
        registry.addResourceHandler("/uploads/**").addResourceLocations(location);
    }
}
