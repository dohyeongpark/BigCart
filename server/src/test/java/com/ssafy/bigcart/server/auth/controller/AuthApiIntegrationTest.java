package com.ssafy.bigcart.server.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class AuthApiIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    MvcTestResult signup(String email, String role) {
        String roleJson = role == null ? "" : ",\"role\":\"" + role + "\"";
        return mvc.post().uri("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"password123\",\"name\":\"테스트\",\"phone\":\"010-1234-5678\"" + roleJson + "}")
                .exchange();
    }

    MvcTestResult login(String email, String password) {
        return mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")
                .exchange();
    }

    @Test
    void 가입하고_로그인한_토큰으로_로그아웃하면_FCM_토큰이_지워진다() throws Exception {
        assertThat(mvc.get().uri("/api/auth/email-check?email=new1@bigcart.test"))
                .hasStatusOk().bodyJson().extractingPath("$.available").isEqualTo(true);
        assertThat(signup("new1@bigcart.test", null)).hasStatus(HttpStatus.CREATED);
        assertThat(mvc.get().uri("/api/auth/email-check?email=NEW1@bigcart.test"))
                .hasStatusOk().bodyJson().extractingPath("$.available").isEqualTo(false);

        MvcTestResult login = login("new1@bigcart.test", "password123");
        assertThat(login).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.role").isEqualTo("CUSTOMER");
            json.assertThat().extractingPath("$.approved").isEqualTo(true);
        });
        String token = JsonPath.read(login.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.accessToken");
        jdbc.update("UPDATE users SET fcm_token = 'device-token' WHERE email = 'new1@bigcart.test'");

        assertThat(mvc.post().uri("/api/auth/logout").header("Authorization", "Bearer " + token))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(jdbc.queryForObject("SELECT fcm_token FROM users WHERE email = 'new1@bigcart.test'", String.class))
                .as("로그아웃하면 푸시를 받지 않아야 한다").isNull();
    }

    @Test
    void 회원권_심사_전인_쇼퍼는_approved_가_false_다() {
        signup("shopper-new@bigcart.test", "SHOPPER");

        assertThat(login("shopper-new@bigcart.test", "password123"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.role").isEqualTo("SHOPPER");
                    json.assertThat().extractingPath("$.approved").isEqualTo(false);
                });
    }

    @Test
    void 이미_가입된_이메일이면_409_EMAIL_DUPLICATED_이다() {
        assertThat(signup("minji@bigcart.test", null))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("EMAIL_DUPLICATED");
    }

    @Test
    void 비밀번호가_틀리면_401_INVALID_CREDENTIALS_이다() {
        assertThat(login("minji@bigcart.test", "wrong-password"))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
    }
}
