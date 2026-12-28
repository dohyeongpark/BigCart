package com.bigcart.server.admin.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.bigcart.server.admin.service.AdminAuthService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AdminAccountInitializerTest {

    AdminAuthService adminAuthService = mock(AdminAuthService.class);

    @Test
    void 이메일과_비밀번호가_둘_다_있으면_그_값으로_관리자_계정을_만든다() {
        new AdminAccountInitializer(adminAuthService, "admin@example.com", "admin-password-1").run(null);

        verify(adminAuthService).createAdminIfAbsent("admin@example.com", "admin-password-1");
    }

    @ParameterizedTest
    @CsvSource({"'',''", "' ',' '", "admin@example.com,''", "'',admin-password-1"})
    void 둘_다_비었거나_하나만_있으면_만들지_않는다(String email, String password) {
        new AdminAccountInitializer(adminAuthService, email, password).run(null);

        verifyNoInteractions(adminAuthService);
    }

    @Test
    void 비밀번호가_규칙에_맞지_않아_만들지_못해도_서버는_그대로_뜬다() {
        doThrow(new IllegalStateException("bigcart.admin.password 는 8자 이상, 72바이트 이하여야 해요"))
                .when(adminAuthService).createAdminIfAbsent(anyString(), anyString());
        AdminAccountInitializer initializer = new AdminAccountInitializer(adminAuthService, "admin@example.com", "short");

        assertThatCode(() -> initializer.run(null)).doesNotThrowAnyException();
    }
}
