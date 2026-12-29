package com.bigcart.server.global.config;

import com.bigcart.server.global.auth.LoginUserArgumentResolver;
import com.bigcart.server.global.web.ResponseHeaderInterceptor;
import java.nio.file.Path;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** @LoginUser 해석기를 등록하고, 공개 업로드 폴더(배달·프로필 사진)를 /uploads 아래로 내려준다. */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    /** 인증 없이 열리는 업로드 폴더(문 앞 배달 사진, 회원 프로필 사진). 회원권 사진 폴더(membership)는 넣지 않는다. */
    private static final List<String> PUBLIC_UPLOAD_FOLDERS = List.of("door", "profile");

    private final LoginUserArgumentResolver loginUserArgumentResolver;
    private final String uploadDir;

    public WebMvcConfig(LoginUserArgumentResolver loginUserArgumentResolver,
                        @Value("${bigcart.upload-dir:uploads}") String uploadDir) {
        this.loginUserArgumentResolver = loginUserArgumentResolver;
        this.uploadDir = uploadDir;
    }

    /** 공개 업로드 폴더의 파일은 브라우저가 내용을 보고 형식을 추측해 열지 못하게 한다. */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ResponseHeaderInterceptor(ResponseHeaderInterceptor.NO_SNIFF))
                .addPathPatterns("/uploads/**");
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(loginUserArgumentResolver);
    }

    /**
     * 공개 폴더마다 저장한 파일 경로(/uploads/door/파일명 등)를 그대로 열 수 있게 한다.
     * 파일 이름에 UUID 가 들어가 추측하기 어렵지만 인증 없이 열린다.
     * 폴더마다 위치를 따로 잡아 주소를 ./ · // 로 바꿔 써도 그 폴더 밖 파일은 열리지 않는다.
     * 회원권 사진은 여기서 내려주지 않고 관리자 웹(/admin/memberships/{id}/photo)에서만 연다(SCRUM-67).
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path root = Path.of(uploadDir).toAbsolutePath().normalize();
        for (String folder : PUBLIC_UPLOAD_FOLDERS) {
            String location = root.resolve(folder).toUri().toString();
            if (!location.endsWith("/")) {
                location += "/";
            }
            registry.addResourceHandler("/uploads/" + folder + "/**").addResourceLocations(location);
        }
    }
}
