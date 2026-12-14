package com.ssafy.bigcart.server.membership.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import com.ssafy.bigcart.server.admin.config.AdminSessionInterceptor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 회원권 사진 제출 API 와 관리자 웹 통합 테스트 (실제 MySQL). 핵심 흐름과 주요 예외만 확인한다.
 * 시드 관리자 비밀번호는 저장소에 없으므로 테스트용 관리자·쇼퍼를 직접 만든다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class MembershipAdminIntegrationTest {

    static final String PASSWORD = "test-password-1";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        Path uploadDir = Files.createTempDirectory("bigcart-uploads");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void 제출하면_PENDING이고_심사_중에_다시_제출하면_INVALID_STATUS다() {
        long shopper = insertUser("SHOPPER");

        assertThat(submit(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PENDING");
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PENDING");
        assertThat(submit(shopper))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_STATUS");
    }

    @Test
    void 관리자가_승인하면_쇼퍼_로그인의_approved가_true이고_알림이_저장된다() {
        long shopper = insertUser("SHOPPER");
        submit(shopper);
        long membershipId = latestMembershipId(shopper);
        String imageUrl = jdbc.queryForObject(
                "SELECT card_image_url FROM shopper_membership WHERE id = ?", String.class, membershipId);
        assertThat(loginApproved(shopper)).isFalse();

        MockHttpSession admin = adminLogin();
        // 관리자 목록에 보이고, 회원권 사진은 관리자 세션에서만 열린다
        assertThat(mvc.get().uri("/admin/memberships").session(admin))
                .hasStatusOk().bodyText().contains(imageUrl);
        assertThat(mvc.get().uri(imageUrl).session(admin)).hasStatusOk();
        assertThat(mvc.get().uri(imageUrl)).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(mvc.post().uri("/admin/memberships/" + membershipId + "/approve").session(admin)
                .param("_csrf", csrf(admin)))
                .hasStatus3xxRedirection();

        assertThat(loginApproved(shopper)).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE user_id = ? AND type = 'MEMBERSHIP_RESULT'",
                Integer.class, shopper)).isEqualTo(1);
    }

    @Test
    void 반려하면_사유가_보이고_다시_제출할_수_있다() {
        long shopper = insertUser("SHOPPER");
        submit(shopper);
        long membershipId = latestMembershipId(shopper);

        MockHttpSession admin = adminLogin();
        assertThat(mvc.post().uri("/admin/memberships/" + membershipId + "/reject").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "사진이 흐려요"))
                .hasStatus3xxRedirection();

        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("REJECTED");
            json.assertThat().extractingPath("$.rejectReason").isEqualTo("사진이 흐려요");
        });
        assertThat(submit(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PENDING");
    }

    @Test
    void 로그인하지_않으면_관리자_화면은_로그인으로_가고_CSRF_토큰이_없으면_403이다() {
        assertThat(mvc.get().uri("/admin/memberships"))
                .hasStatus3xxRedirection().hasRedirectedUrl("/admin/login");

        MockHttpSession admin = adminLogin();
        assertThat(mvc.post().uri("/admin/memberships/1/approve").session(admin))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    private MvcTestResult submit(long shopper) {
        MockMultipartFile image = new MockMultipartFile("image", "card.jpg", "image/jpeg", new byte[] {1, 2, 3});
        return mvc.post().uri("/api/shoppers/membership").multipart().file(image)
                .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult getStatus(long shopper) {
        return mvc.get().uri("/api/shoppers/membership")
                .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    private MockHttpSession adminLogin() {
        long adminId = insertUser("ADMIN");
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, adminId);
        MvcTestResult result = mvc.post().uri("/admin/login").param("email", email).param("password", PASSWORD)
                .exchange();
        assertThat(result).hasStatus3xxRedirection().hasRedirectedUrl("/admin/memberships");
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private static String csrf(MockHttpSession session) {
        return (String) session.getAttribute(AdminSessionInterceptor.CSRF_TOKEN);
    }

    private boolean loginApproved(long userId) {
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
        MvcTestResult result = mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}").exchange();
        assertThat(result).hasStatusOk();
        return result.getResponse().getContentAsByteArray().length > 0
                && new String(result.getResponse().getContentAsByteArray()).contains("\"approved\":true");
    }

    private long latestMembershipId(long userId) {
        return jdbc.queryForObject("SELECT MAX(id) FROM shopper_membership WHERE user_id = ?", Long.class, userId);
    }

    private long insertUser(String role) {
        return new SimpleJdbcInsert(jdbc).withTableName("users")
                .usingColumns("email", "password_hash", "name", "phone", "role")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("email", role.toLowerCase() + "-" + System.nanoTime() + "@bigcart.test",
                        "password_hash", passwordEncoder.encode(PASSWORD), "name", "테스트" + role,
                        "phone", "010-0000-9999", "role", role))
                .longValue();
    }
}
