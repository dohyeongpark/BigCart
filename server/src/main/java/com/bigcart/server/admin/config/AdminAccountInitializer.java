package com.bigcart.server.admin.config;

import com.bigcart.server.admin.service.AdminAuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 서버가 뜰 때 관리자 웹 계정을 만든다. 관리자 계정은 앱으로 가입할 수 없고 시드 SQL 에도 두지 않는다
 * (비밀번호 해시가 저장소에 남지 않게 한다).
 * bigcart.admin.email·bigcart.admin.password(환경 변수 BIGCART_ADMIN_EMAIL·BIGCART_ADMIN_PASSWORD)가 둘 다 있을 때만,
 * 그 이메일의 회원이 없을 때만 만든다. 이미 있는 계정의 비밀번호는 바꾸지 않는다.
 * 값이 잘못돼 만들지 못해도 서버는 그대로 뜬다. 관리자 웹 설정 하나 때문에 주문 서버까지 멈추지 않게 오류 로그만 남긴다.
 */
@Component
public class AdminAccountInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminAccountInitializer.class);

    private final AdminAuthService adminAuthService;
    private final String email;
    private final String password;

    public AdminAccountInitializer(AdminAuthService adminAuthService,
                                   @Value("${bigcart.admin.email:}") String email,
                                   @Value("${bigcart.admin.password:}") String password) {
        this.adminAuthService = adminAuthService;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() && password.isBlank()) {
            return;
        }
        if (email.isBlank() || password.isBlank()) {
            log.warn("bigcart.admin.email 과 bigcart.admin.password 중 하나만 있어 관리자 계정을 만들지 않았어요.");
            return;
        }
        try {
            adminAuthService.createAdminIfAbsent(email, password);
        } catch (IllegalStateException e) {
            // 비밀번호가 8자보다 짧거나 72바이트를 넘는 경우
            log.error("관리자 계정을 만들지 못했어요: {}", e.getMessage());
        }
    }
}
