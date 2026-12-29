package com.bigcart.server.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import com.bigcart.server.admin.config.AdminSessionInterceptor;
import com.bigcart.server.member.mapper.MemberMapper;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 관리자 계정을 회원 기능과 떼어 놓는다.
 * - 열려 있는 관리자 세션은 요청마다 그 계정이 아직 관리자인지, 비밀번호가 그대로인지 다시 확인한다.
 * - 앱 로그인·아이디 찾기·비밀번호 재설정은 관리자 계정을 없는 계정과 같게 답한다.
 * - 관리자 웹 응답은 저장해 두지 못하게 내려준다.
 */
@SpringBootTest(properties = "bigcart.auth.log-verification-code=true")
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class AdminAccountIsolationIntegrationTest {

    static final String PASSWORD = "test-password-1";
    static final String LOGIN_PAGE = "/admin/login";
    static final String LIST = "/admin/memberships";

    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        uploadDir = Files.createTempDirectory("bigcart-uploads");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    MemberMapper memberMapper;

    // ---- 열려 있는 세션 ----

    @Test
    void 바뀐_것이_없으면_세션은_계속_열려_있다() {
        MockHttpSession admin = adminLogin(insertUser("ADMIN", "관리자"));

        for (int i = 0; i < 3; i++) {
            assertThat(mvc.get().uri(LIST).session(admin)).hasStatusOk();
        }
        assertThat(admin.isInvalid()).isFalse();
    }

    @Test
    void 관리자_역할이_내려가면_열려_있던_세션이_끊기고_역할을_되돌려도_살아나지_않는다() {
        long adminId = insertUser("ADMIN", "관리자");
        long shopper = insertUser("SHOPPER", "테스트쇼퍼");
        long membershipId = insertPendingMembership(shopper, "/x.jpg");
        MockHttpSession admin = adminLogin(adminId);
        String csrf = (String) admin.getAttribute(AdminSessionInterceptor.CSRF_TOKEN);
        assertThat(mvc.get().uri(LIST).session(admin)).hasStatusOk();

        jdbc.update("UPDATE users SET role = 'CUSTOMER' WHERE id = ?", adminId);

        // 화면도, 승인 같은 동작도 더는 되지 않는다.
        assertThat(mvc.post().uri(LIST + "/" + membershipId + "/approve").session(admin).param("_csrf", csrf))
                .hasStatus3xxRedirection().hasRedirectedUrl(LOGIN_PAGE);
        assertThat(membershipStatus(membershipId)).isEqualTo("PENDING");
        assertThat(admin.isInvalid()).isTrue();

        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", adminId);
        MockHttpSession reused = new MockHttpSession();
        assertThat(mvc.get().uri(LIST).session(reused)).hasStatus3xxRedirection().hasRedirectedUrl(LOGIN_PAGE);
    }

    @Test
    void 비밀번호가_바뀌면_그_전에_열린_세션이_끊기고_새_비밀번호로_다시_로그인하면_열린다() {
        long adminId = insertUser("ADMIN", "관리자");
        MockHttpSession before = adminLogin(adminId);
        assertThat(mvc.get().uri(LIST).session(before)).hasStatusOk();

        // 비밀번호를 바꾸는 길은 모두 이 매퍼를 지난다(토큰 버전이 같이 오른다).
        memberMapper.updatePasswordHash(adminId, passwordEncoder.encode("new-password-2"));

        assertThat(mvc.get().uri(LIST).session(before)).hasStatus3xxRedirection().hasRedirectedUrl(LOGIN_PAGE);
        assertThat(before.isInvalid()).isTrue();

        MvcTestResult login = mvc.post().uri(LOGIN_PAGE).param("email", emailOf(adminId))
                .param("password", "new-password-2").exchange();
        assertThat(login).hasStatus3xxRedirection().hasRedirectedUrl(LIST);
        assertThat(mvc.get().uri(LIST).session((MockHttpSession) login.getRequest().getSession(false))).hasStatusOk();
    }

    @Test
    void 계정이_없어지면_열려_있던_세션이_끊긴다() {
        long adminId = insertUser("ADMIN", "관리자");
        MockHttpSession admin = adminLogin(adminId);

        jdbc.update("DELETE FROM users WHERE id = ?", adminId);

        assertThat(mvc.get().uri(LIST).session(admin)).hasStatus3xxRedirection().hasRedirectedUrl(LOGIN_PAGE);
        assertThat(admin.isInvalid()).isTrue();
    }

    @Test
    void 관리자_세션_값만_있고_로그인_때의_토큰_버전이_없는_세션은_받지_않는다() {
        long adminId = insertUser("ADMIN", "관리자");
        MockHttpSession forged = new MockHttpSession();
        forged.setAttribute(AdminSessionInterceptor.ADMIN_ID, adminId);

        assertThat(mvc.get().uri(LIST).session(forged)).hasStatus3xxRedirection().hasRedirectedUrl(LOGIN_PAGE);
    }

    // ---- 회원용 API ----

    @Test
    void 앱_로그인은_관리자_계정을_없는_계정과_똑같이_답하고_토큰을_주지_않는다() throws Exception {
        long adminId = insertUser("ADMIN", "관리자");
        String missing = body(postJson("/api/auth/login",
                "{\"email\":\"nobody-" + System.nanoTime() + "@bigcart.test\",\"password\":\"" + PASSWORD + "\"}"));

        // 맞는 비밀번호로 여러 번 해도 같은 답이다. 없는 계정처럼 시도 횟수도 세지 않아 429 로 바뀌지 않는다.
        for (int i = 1; i <= 7; i++) {
            MvcTestResult result = postJson("/api/auth/login",
                    "{\"email\":\"" + emailOf(adminId) + "\",\"password\":\"" + PASSWORD + "\"}");
            assertThat(result).as(i + "번째").hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(body(result)).as(i + "번째").isEqualTo(missing).contains("INVALID_CREDENTIALS").doesNotContain("token");
        }
        // 관리자 웹 로그인은 그대로 된다.
        assertThat(adminLogin(adminId).getAttribute(AdminSessionInterceptor.ADMIN_ID)).isEqualTo(adminId);
    }

    @Test
    void 비밀번호_재설정은_관리자_계정에_인증번호를_보내지_않고_없는_계정과_똑같이_답한다() throws Exception {
        long adminId = insertUser("ADMIN", "관리자");
        long customer = insertUser("CUSTOMER", "테스트고객");
        String missingCode = body(postJson("/api/auth/password-reset/code",
                "{\"email\":\"nobody-" + System.nanoTime() + "@bigcart.test\",\"name\":\"관리자\"}"));
        String missingVerify = body(postJson("/api/auth/password-reset/verify",
                "{\"email\":\"nobody-" + System.nanoTime() + "@bigcart.test\",\"code\":\"000000\"}"));

        // 같은 요청이 일반 회원에게는 인증번호를 보낸다(이 테스트는 메일 대신 로그에 남기는 설정이다).
        assertThat(postJson("/api/auth/password-reset/code",
                "{\"email\":\"" + emailOf(customer) + "\",\"name\":\"테스트고객\"}")).hasStatusOk();

        MvcTestResult code = postJson("/api/auth/password-reset/code",
                "{\"email\":\"" + emailOf(adminId) + "\",\"name\":\"관리자\"}");
        assertThat(code).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(body(code)).isEqualTo(missingCode).contains("MEMBER_NOT_FOUND");

        MvcTestResult verify = postJson("/api/auth/password-reset/verify",
                "{\"email\":\"" + emailOf(adminId) + "\",\"code\":\"000000\"}");
        assertThat(verify).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(body(verify)).isEqualTo(missingVerify).contains("VERIFICATION_CODE_EXPIRED");
    }

    @Test
    void 아이디_찾기는_관리자_계정을_알려_주지_않는다() throws Exception {
        long adminId = insertUser("ADMIN", "관리자");
        jdbc.update("UPDATE users SET phone = '010-7777-0001' WHERE id = ?", adminId);
        long customer = insertUser("CUSTOMER", "아이디찾기고객");
        jdbc.update("UPDATE users SET phone = '010-7777-0002' WHERE id = ?", customer);
        String missing = body(postJson("/api/auth/find-email", "{\"name\":\"없는사람\",\"phone\":\"010-7777-0009\"}"));

        assertThat(postJson("/api/auth/find-email", "{\"name\":\"아이디찾기고객\",\"phone\":\"010-7777-0002\"}"))
                .hasStatusOk();
        MvcTestResult admin = postJson("/api/auth/find-email", "{\"name\":\"관리자\",\"phone\":\"010-7777-0001\"}");
        assertThat(admin).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(body(admin)).isEqualTo(missing).contains("MEMBER_NOT_FOUND");
    }

    // ---- 응답 헤더 ----

    @Test
    void 관리자_웹_응답은_저장해_두지_못하게_하고_형식_추측도_막는다() throws Exception {
        long shopper = insertUser("SHOPPER", "테스트쇼퍼");
        Files.createDirectories(uploadDir.resolve("membership"));
        Files.write(uploadDir.resolve("membership/header-check.jpg"), TestImages.jpeg());
        long membershipId = insertPendingMembership(shopper, "/uploads/membership/header-check.jpg");
        MockHttpSession admin = adminLogin(insertUser("ADMIN", "관리자"));

        // 로그인 화면, 로그인 화면으로 돌려보내는 응답, 목록, 회원권 사진
        assertNoStore(mvc.get().uri(LOGIN_PAGE).exchange(), HttpStatus.OK);
        assertNoStore(mvc.get().uri(LIST).exchange(), HttpStatus.FOUND);
        assertNoStore(mvc.get().uri(LIST).session(admin).exchange(), HttpStatus.OK);
        MvcTestResult photo = mvc.get().uri(LIST + "/" + membershipId + "/photo").session(admin).exchange();
        assertNoStore(photo, HttpStatus.OK);
        assertThat(photo).hasContentType(MediaType.IMAGE_JPEG);
    }

    // ---- 도우미 ----

    private static void assertNoStore(MvcTestResult result, HttpStatus status) {
        assertThat(result).hasStatus(status);
        assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(result.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    private static String body(MvcTestResult result) throws Exception {
        return result.getResponse().getContentAsString();
    }

    private MvcTestResult postJson(String uri, String body) {
        return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MockHttpSession adminLogin(long adminId) {
        MvcTestResult result = mvc.post().uri(LOGIN_PAGE).param("email", emailOf(adminId)).param("password", PASSWORD)
                .exchange();
        assertThat(result).hasStatus3xxRedirection().hasRedirectedUrl(LIST);
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private String emailOf(long userId) {
        return jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
    }

    private String membershipStatus(long membershipId) {
        return jdbc.queryForObject("SELECT status FROM shopper_membership WHERE id = ?", String.class, membershipId);
    }

    private long insertPendingMembership(long shopperId, String imageUrl) {
        return new SimpleJdbcInsert(jdbc).withTableName("shopper_membership")
                .usingColumns("user_id", "card_image_url", "status").usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("user_id", shopperId, "card_image_url", imageUrl, "status", "PENDING"))
                .longValue();
    }

    private long insertUser(String role, String name) {
        return new SimpleJdbcInsert(jdbc).withTableName("users")
                .usingColumns("email", "password_hash", "name", "phone", "role")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("email", role.toLowerCase() + "-" + System.nanoTime() + "@bigcart.test",
                        "password_hash", passwordEncoder.encode(PASSWORD), "name", name,
                        "phone", "010-0000-9999", "role", role))
                .longValue();
    }
}
