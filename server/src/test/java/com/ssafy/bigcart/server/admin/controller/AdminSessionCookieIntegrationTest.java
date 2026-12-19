package com.ssafy.bigcart.server.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 관리자 세션 쿠키를 실제 Tomcat 으로 확인한다.
 * MockMvc 는 세션 쿠키 속성과 주소에 세션 id 를 붙이는 동작을 재현하지 못한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(MySqlTestcontainersConfig.class)
class AdminSessionCookieIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void 관리자_로그인_쿠키는_Secure_HttpOnly_SameSite_이고_이동_주소에_세션_id_가_없다() throws Exception {
        jdbc.update("INSERT INTO users (email, password_hash, name, phone, role) VALUES (?, ?, ?, ?, 'ADMIN')",
                "cookie-admin@bigcart.test", passwordEncoder.encode("test-password-1"), "테스트관리자", "010-0000-9999");

        // 기본 HttpClient 는 이동(302)을 따라가지 않고 쿠키도 저장하지 않아서 로그인 응답 그대로 볼 수 있다
        HttpResponse<Void> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/admin/login"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(
                                "email=cookie-admin%40bigcart.test&password=test-password-1"))
                        .build(),
                HttpResponse.BodyHandlers.discarding());

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(location ->
                assertThat(location).endsWith("/admin/memberships").doesNotContainIgnoringCase("jsessionid"));
        assertThat(response.headers().allValues("Set-Cookie")).isNotEmpty().allSatisfy(cookie ->
                assertThat(cookie).startsWith("JSESSIONID=").contains("HttpOnly", "Secure", "SameSite=Lax"));
    }
}
