package com.bigcart.server.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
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

/**
 * 아이디 찾기의 접속 주소별 횟수 제한 (실제 MySQL). 횟수 세는 규칙 자체는 FindEmailAttemptLimiterTest 가 본다.
 * 횟수는 서버 메모리에 주소별로 남으므로 테스트마다 다른 주소를 쓴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class FindEmailLimitIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 같은_주소에서_5번_넘게_찾으면_가입된_회원도_TOO_MANY_REQUESTS이고_다른_주소에서는_찾을_수_있다() {
        jdbc.update("INSERT INTO users (email, password_hash, name, phone, role) "
                + "VALUES ('limit-find@bigcart.test', 'x', '찾기제한', '010-7777-8888', 'CUSTOMER')");
        String guessing = "203.0.113.50";

        // 이름·전화번호를 바꿔 가며 찾는다. 없는 회원이어도 한 번으로 센다
        for (int i = 0; i < 5; i++) {
            assertThat(findEmailFrom(guessing, "없는사람" + i, "0109999000" + i))
                    .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("MEMBER_NOT_FOUND");
        }
        assertThat(findEmailFrom(guessing, "찾기제한", "01077778888"))
                .hasStatus(HttpStatus.TOO_MANY_REQUESTS).bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("TOO_MANY_REQUESTS");
                    json.assertThat().extractingPath("$.message")
                            .isEqualTo("아이디 찾기를 여러 번 시도했어요. 10분 뒤에 다시 시도해 주세요.");
                });

        assertThat(findEmailFrom("203.0.113.51", "찾기제한", "01077778888"))
                .hasStatusOk().bodyJson().extractingPath("$.maskedEmail").isEqualTo("li***@bigcart.test");
    }

    @Test
    void 찾은_요청도_횟수에_들어가_아는_회원을_사이에_끼워도_계속_물어볼_수_없다() {
        jdbc.update("INSERT INTO users (email, password_hash, name, phone, role) "
                + "VALUES ('known-find@bigcart.test', 'x', '아는회원', '010-7777-9999', 'CUSTOMER')");
        String guessing = "203.0.113.60";

        for (int i = 0; i < 5; i++) {
            assertThat(findEmailFrom(guessing, "아는회원", "01077779999")).hasStatusOk();
        }
        assertThat(findEmailFrom(guessing, "아는회원", "01077779999"))
                .hasStatus(HttpStatus.TOO_MANY_REQUESTS).bodyJson().extractingPath("$.code").isEqualTo("TOO_MANY_REQUESTS");
    }

    @Test
    void 형식이_틀려_찾기까지_가지_않은_요청은_세지_않는다() {
        String ip = "203.0.113.70";
        for (int i = 0; i < 7; i++) {
            assertThat(findEmailFrom(ip, "", "01077778888"))
                    .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        }
        assertThat(findEmailFrom(ip, "없는사람", "01099990000"))
                .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("MEMBER_NOT_FOUND");
    }

    private MvcTestResult findEmailFrom(String clientIp, String name, String phone) {
        return mvc.post().uri("/api/auth/find-email").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"phone\":\"" + phone + "\"}")
                .with(request -> {
                    request.setRemoteAddr(clientIp);
                    return request;
                })
                .exchange();
    }
}
