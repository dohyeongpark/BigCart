package com.bigcart.server.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.admin.service.AdminAuthService;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 관리자 로그인을 실제 Tomcat 으로 확인한다: 세션 쿠키, 프록시 뒤에서 접속 주소마다 세는 로그인 시도 제한,
 * 서버가 뜰 때 설정으로 만드는 관리자 계정.
 * MockMvc 는 세션 쿠키 속성과 주소에 세션 id 를 붙이는 동작, X-Forwarded-For 를 접속 주소로 바꾸는 필터를 재현하지 못한다.
 * 운영(compose.prod.yaml)처럼 server.forward-headers-strategy=framework 로 띄운다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.forward-headers-strategy=framework",
        "bigcart.admin.email=" + AdminSessionCookieIntegrationTest.BOOT_ADMIN_EMAIL,
        "bigcart.admin.password=" + AdminSessionCookieIntegrationTest.BOOT_ADMIN_PASSWORD})
@Import(MySqlTestcontainersConfig.class)
class AdminSessionCookieIntegrationTest {

    static final String BOOT_ADMIN_EMAIL = "boot-admin@bigcart.test";
    static final String BOOT_ADMIN_PASSWORD = "boot-password-1";
    static final String PASSWORD = "test-password-1";
    static final String WRONG_LOGIN = "이메일 또는 비밀번호가 맞지 않거나 관리자 계정이 아니에요.";
    static final String TOO_MANY_LOGINS = "로그인을 여러 번 틀렸어요. 10분 뒤에 다시 시도해 주세요.";

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    AdminAuthService adminAuthService;

    @Test
    void 관리자_로그인_쿠키는_Secure_HttpOnly_SameSite_이고_이동_주소에_세션_id_가_없다() throws Exception {
        insertUser("cookie-admin@bigcart.test", "ADMIN");

        HttpResponse<String> response = adminLogin("cookie-admin@bigcart.test", PASSWORD, null);

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(location ->
                assertThat(location).endsWith("/admin/memberships").doesNotContainIgnoringCase("jsessionid"));
        assertThat(response.headers().allValues("Set-Cookie")).isNotEmpty().allSatisfy(cookie ->
                assertThat(cookie).startsWith("JSESSIONID=").contains("HttpOnly", "Secure", "SameSite=Lax"));
    }

    @Test
    void 관리자_로그인을_5번_틀리면_맞는_비밀번호도_막히고_프록시가_알려_준_접속_주소가_다르면_따로_센다() throws Exception {
        insertUser("limit-admin@bigcart.test", "ADMIN");
        for (int i = 1; i <= 5; i++) {
            HttpResponse<String> wrong = adminLogin("limit-admin@bigcart.test", "wrong-password", "198.51.100.9");
            assertThat(wrong.statusCode()).as(i + "번째").isEqualTo(200);
            assertThat(wrong.body()).as(i + "번째").contains(WRONG_LOGIN).doesNotContain(TOO_MANY_LOGINS);
        }

        HttpResponse<String> blocked = adminLogin("limit-admin@bigcart.test", PASSWORD, "198.51.100.9");
        assertThat(blocked.statusCode()).as("막힌 동안에는 맞는 비밀번호로도 들어가지 못한다").isEqualTo(200);
        assertThat(blocked.body()).contains(TOO_MANY_LOGINS);
        assertThat(blocked.headers().allValues("Set-Cookie")).isEmpty();

        // 운영에서는 Caddy 가 X-Forwarded-For 에 실제 접속 주소를 넣는다. 서버가 그 주소로 세지 않고 프록시 주소 하나로 세면
        // 남이 5번 틀리는 것만으로 관리자가 자기 자리에서도 막힌다.
        HttpResponse<String> fromOtherAddress = adminLogin("limit-admin@bigcart.test", PASSWORD, "203.0.113.7");
        // 프록시 헤더가 붙은 요청의 이동은 302 가 아니라 303 으로 나간다(Spring ForwardedHeaderFilter 의 상대 주소 이동)
        assertThat(fromOtherAddress.statusCode()).isBetween(300, 399);
        assertThat(fromOtherAddress.headers().firstValue("Location")).hasValueSatisfying(location ->
                assertThat(location).endsWith("/admin/memberships"));
    }

    @Test
    void 관리자가_아닌_회원은_맞는_비밀번호로도_관리자_웹에_로그인하지_못하고_시도_횟수도_센다() throws Exception {
        insertUser("not-admin@bigcart.test", "CUSTOMER");
        for (int i = 1; i <= 5; i++) {
            HttpResponse<String> refused = adminLogin("not-admin@bigcart.test", PASSWORD, "198.51.100.10");
            assertThat(refused.statusCode()).as(i + "번째").isEqualTo(200);
            assertThat(refused.body()).as(i + "번째").contains(WRONG_LOGIN);
        }

        assertThat(adminLogin("not-admin@bigcart.test", PASSWORD, "198.51.100.10").body()).contains(TOO_MANY_LOGINS);
    }

    @Test
    void 서버가_뜰_때_설정에_적은_관리자_계정을_만들고_그_계정으로_로그인된다() throws Exception {
        Map<String, Object> admin = jdbc.queryForMap(
                "SELECT role, name, password_hash, token_version FROM users WHERE email = ?", BOOT_ADMIN_EMAIL);

        assertThat(admin).containsEntry("role", "ADMIN").containsEntry("name", "관리자");
        assertThat((String) admin.get("password_hash"))
                .as("비밀번호는 해시로만 저장한다")
                .doesNotContain(BOOT_ADMIN_PASSWORD)
                .matches(hash -> passwordEncoder.matches(BOOT_ADMIN_PASSWORD, hash));
        assertThat(adminLogin(BOOT_ADMIN_EMAIL, BOOT_ADMIN_PASSWORD, null).statusCode()).isEqualTo(302);
    }

    @Test
    void 이미_있는_관리자_계정은_다시_만들지_않고_비밀번호도_그대로_둔다() {
        String before = passwordHash(BOOT_ADMIN_EMAIL);

        adminAuthService.createAdminIfAbsent(" Boot-Admin@BigCart.test ", "another-password-2");

        assertThat(countUsers(BOOT_ADMIN_EMAIL)).isEqualTo(1);
        assertThat(passwordHash(BOOT_ADMIN_EMAIL)).isEqualTo(before);
    }

    @Test
    void 관리자로_정한_이메일을_다른_회원이_쓰고_있으면_그_회원을_관리자로_바꾸지_않는다() {
        insertUser("taken@bigcart.test", "CUSTOMER");
        String before = passwordHash("taken@bigcart.test");

        adminAuthService.createAdminIfAbsent("taken@bigcart.test", "another-password-2");

        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE email = 'taken@bigcart.test'", String.class))
                .isEqualTo("CUSTOMER");
        assertThat(passwordHash("taken@bigcart.test")).isEqualTo(before);
    }

    @Test
    void 관리자_비밀번호가_8자보다_짧거나_72바이트를_넘으면_계정을_만들지_않는다() {
        assertThatThrownBy(() -> adminAuthService.createAdminIfAbsent("short-password@bigcart.test", "1234567"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> adminAuthService.createAdminIfAbsent("long-password@bigcart.test", "가".repeat(25)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(countUsers("short-password@bigcart.test")).isZero();
        assertThat(countUsers("long-password@bigcart.test")).isZero();
    }

    /**
     * 관리자 로그인 폼을 보낸다. forwardedFor 가 있으면 프록시(Caddy)가 붙이는 X-Forwarded-For 로 보낸다.
     * 기본 HttpClient 는 이동(302)을 따라가지 않고 쿠키도 저장하지 않아서 로그인 응답 그대로 볼 수 있다.
     */
    private HttpResponse<String> adminLogin(String email, String password, String forwardedFor) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/admin/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("email=" + URLEncoder.encode(email, StandardCharsets.UTF_8)
                        + "&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8)));
        if (forwardedFor != null) {
            request.header("X-Forwarded-For", forwardedFor);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private void insertUser(String email, String role) {
        jdbc.update("INSERT INTO users (email, password_hash, name, phone, role) VALUES (?, ?, ?, ?, ?)",
                email, passwordEncoder.encode(PASSWORD), "테스트회원", "010-0000-9999", role);
    }

    private String passwordHash(String email) {
        return jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, email);
    }

    private int countUsers(String email) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email);
    }
}
