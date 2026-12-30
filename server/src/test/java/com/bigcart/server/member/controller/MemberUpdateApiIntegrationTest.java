package com.bigcart.server.member.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 내 정보(이름·휴대폰 번호) 수정 API 와, 닉네임에 쓸 수 없는 글자가 API 에서 막히는지 확인한다 (실제 MySQL).
 * 글자 규칙 자체는 NicknameCharacterRuleTest 가 본다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class MemberUpdateApiIntegrationTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 이름과_휴대폰_번호를_고치면_바뀐_내_정보를_돌려주고_아이디_찾기도_새_값으로_찾는다() {
        // 같은 클래스의 다른 테스트가 만든 회원(이름·번호가 기본값)과 겹치지 않게, 이 회원만의 옛 이름·번호를 쓴다.
        long member = insertMember("update-me@bigcart.test", "CUSTOMER", "예전이름", "010-9090-1212");

        assertThat(updateMe(member, "CUSTOMER", "{\"name\":\"  새이름 \",\"phone\":\"010-2222-3333\"}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.name").isEqualTo("새이름");
                    json.assertThat().extractingPath("$.phone").isEqualTo("010-2222-3333");
                    json.assertThat().extractingPath("$.email").isEqualTo("update-me@bigcart.test");
                });
        assertThat(jdbc.queryForMap("SELECT name, phone FROM users WHERE id = ?", member))
                .containsEntry("name", "새이름").containsEntry("phone", "010-2222-3333");
        assertThat(mvc.get().uri("/api/members/me").header("X-User-Id", member))
                .hasStatusOk().bodyJson().extractingPath("$.name").isEqualTo("새이름");

        assertThat(findEmail("새이름", "01022223333"))
                .hasStatusOk().bodyJson().extractingPath("$.maskedEmail").isEqualTo("up***@bigcart.test");
        assertThat(findEmail("예전이름", "01090901212"))
                .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("MEMBER_NOT_FOUND");
    }

    @Test
    void 쇼퍼도_고칠_수_있고_이메일과_역할은_보내도_바뀌지_않는다() {
        long shopper = insertMember("update-shopper@bigcart.test", "SHOPPER");

        assertThat(updateMe(shopper, "SHOPPER", "{\"name\":\"새쇼퍼\",\"phone\":\"01033334444\","
                + "\"email\":\"other@bigcart.test\",\"role\":\"ADMIN\"}"))
                .hasStatusOk().bodyJson().extractingPath("$.email").isEqualTo("update-shopper@bigcart.test");

        assertThat(jdbc.queryForMap("SELECT email, name, phone, role FROM users WHERE id = ?", shopper))
                .containsEntry("email", "update-shopper@bigcart.test").containsEntry("name", "새쇼퍼")
                .containsEntry("phone", "01033334444").containsEntry("role", "SHOPPER");
    }

    static Stream<Arguments> 형식이_틀린_요청() {
        return Stream.of(
                Arguments.of("이름이 빈칸", "{\"name\":\"   \",\"phone\":\"010-2222-3333\"}"),
                Arguments.of("이름이 없음", "{\"phone\":\"010-2222-3333\"}"),
                Arguments.of("이름이 50자를 넘음", "{\"name\":\"" + "가".repeat(51) + "\",\"phone\":\"010-2222-3333\"}"),
                Arguments.of("탈퇴한 회원 자리에 쓰는 이름", "{\"name\":\"탈퇴한 회원\",\"phone\":\"010-2222-3333\"}"),
                Arguments.of("휴대폰 번호가 없음", "{\"name\":\"새이름\"}"),
                Arguments.of("휴대폰 번호가 짧음", "{\"name\":\"새이름\",\"phone\":\"010-123\"}"),
                Arguments.of("휴대폰 번호가 01 로 시작하지 않음", "{\"name\":\"새이름\",\"phone\":\"02-1234-5678\"}"),
                Arguments.of("휴대폰 번호에 글자", "{\"name\":\"새이름\",\"phone\":\"010-abcd-5678\"}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("형식이_틀린_요청")
    void 가입과_같은_형식_규칙을_어기면_INVALID_INPUT이고_바뀌지_않는다(String what, String body) {
        long member = insertMember("update-invalid-" + System.nanoTime() + "@bigcart.test", "CUSTOMER");

        assertThat(updateMe(member, "CUSTOMER", body))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");

        assertThat(jdbc.queryForMap("SELECT name, phone FROM users WHERE id = ?", member))
                .containsEntry("name", "고치기전").containsEntry("phone", "010-1111-2222");
    }

    @Test
    void 로그인하지_않으면_UNAUTHORIZED다() {
        assertThat(mvc.put().uri("/api/members/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"새이름\",\"phone\":\"010-2222-3333\"}"))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
    }

    @Test
    void 닉네임에_보이지_않는_글자나_줄바꿈이_있으면_변경_확인_가입_모두_INVALID_INPUT이다() {
        long member = insertMember("nickname-chars@bigcart.test", "CUSTOMER");
        // JSON 의 \\u200B 는 폭 없는 빈칸, \\n 은 줄바꿈, \\u3164 는 한글 채움 문자(빈 닉네임처럼 보인다)
        for (String nickname : new String[] {"장보\\u200B기왕", "장보\\n기왕", "\\u3164\\u3164\\u3164", "장보\\u202E기왕"}) {
            assertThat(mvc.put().uri("/api/members/me/nickname").header("X-User-Id", member)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"" + nickname + "\"}"))
                    .as(nickname)
                    .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
            assertThat(mvc.post().uri("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"hidden-" + System.nanoTime() + "@bigcart.test\",\"password\":\"password123\","
                            + "\"name\":\"테스트\",\"phone\":\"010-1234-5678\",\"nickname\":\"" + nickname + "\"}"))
                    .as(nickname)
                    .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        }
        assertThat(mvc.get().uri("/api/auth/nickname-check").param("nickname", "장보\u200B기왕"))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        assertThat(jdbc.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, member)).isNull();

        // 이모지는 그대로 쓸 수 있다(하트 U+2764 U+FE0F)
        assertThat(mvc.put().uri("/api/members/me/nickname").header("X-User-Id", member)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"장보기\\u2764\\uFE0F\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(jdbc.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, member))
                .isEqualTo("장보기\u2764\uFE0F");
    }

    // ---- 도우미 ----

    private MvcTestResult updateMe(long userId, String role, String body) {
        return mvc.put().uri("/api/members/me").header("X-User-Id", userId).header("X-User-Role", role)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult findEmail(String name, String phone) {
        return mvc.post().uri("/api/auth/find-email").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"phone\":\"" + phone + "\"}").exchange();
    }

    private long insertMember(String email, String role) {
        return insertMember(email, role, "고치기전", "010-1111-2222");
    }

    private long insertMember(String email, String role, String name, String phone) {
        return new SimpleJdbcInsert(jdbc).withTableName("users")
                .usingColumns("email", "password_hash", "name", "phone", "role")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("email", email, "password_hash", "x", "name", name,
                        "phone", phone, "role", role))
                .longValue();
    }
}
