package com.ssafy.bigcart.server.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import com.ssafy.bigcart.server.auth.service.VerificationCodeSender;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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

    /** 메일 대신 인증번호를 가로챈다. */
    @MockitoBean
    VerificationCodeSender verificationCodeSender;

    MvcTestResult signup(String email, String role) {
        return signup(email, role, null);
    }

    MvcTestResult signup(String email, String role, String nickname) {
        String roleJson = role == null ? "" : ",\"role\":\"" + role + "\"";
        String nicknameJson = nickname == null ? "" : ",\"nickname\":\"" + nickname + "\"";
        return mvc.post().uri("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"password123\",\"name\":\"테스트\",\"phone\":\"010-1234-5678\""
                        + roleJson + nicknameJson + "}")
                .exchange();
    }

    MvcTestResult checkNickname(String nickname) {
        return mvc.get().uri("/api/auth/nickname-check").param("nickname", nickname).exchange();
    }

    MvcTestResult changeNickname(String token, String json) {
        return mvc.put().uri("/api/members/me/nickname").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    String loginToken(String email) throws Exception {
        return JsonPath.read(login(email, "password123").getResponse()
                .getContentAsString(StandardCharsets.UTF_8), "$.accessToken");
    }

    MvcTestResult login(String email, String password) {
        return mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")
                .exchange();
    }

    MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    /** 인증번호를 요청하고 메일로 나간 인증번호를 돌려준다. */
    String requestResetCode(String email, String name) {
        assertThat(post("/api/auth/password-reset/code", "{\"email\":\"" + email + "\",\"name\":\"" + name + "\"}"))
                .hasStatusOk().bodyJson().extractingPath("$.expiresInSeconds").isEqualTo(180);
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(verificationCodeSender).send(eq(email), code.capture());
        return code.getValue();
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
    void 닉네임을_정해_가입하면_내_정보에_보이고_같은_닉네임으로는_가입할_수_없다() throws Exception {
        assertThat(checkNickname("장보기왕")).hasStatusOk().bodyJson().extractingPath("$.available").isEqualTo(true);
        assertThat(signup("nick1@bigcart.test", null, "  장보기왕 ")).hasStatus(HttpStatus.CREATED);

        String token = loginToken("nick1@bigcart.test");
        assertThat(mvc.get().uri("/api/members/me").header("Authorization", "Bearer " + token))
                .as("앞뒤 공백을 뺀 값으로 저장된다")
                .hasStatusOk().bodyJson().extractingPath("$.nickname").isEqualTo("장보기왕");
        assertThat(checkNickname("장보기왕")).hasStatusOk().bodyJson().extractingPath("$.available").isEqualTo(false);
        assertThat(signup("nick2@bigcart.test", null, "장보기왕"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("NICKNAME_DUPLICATED");
    }

    @Test
    void 닉네임이_2자보다_짧으면_400_INVALID_INPUT_이다() {
        assertThat(checkNickname(" 가 "))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    @Test
    void 닉네임을_바꾸면_내_정보에_보이고_남의_닉네임과_빈_값으로는_바꿀_수_없다() throws Exception {
        signup("change1@bigcart.test", null, "바꾸기전");
        signup("change2@bigcart.test", null, "먼저쓴닉네임");
        String token = loginToken("change1@bigcart.test");

        assertThat(changeNickname(token, "{\"nickname\":\" Cart왕 \"}")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(changeNickname(token, "{\"nickname\":\"Cart왕\"}"))
                .as("지금 닉네임을 다시 보내도 된다").hasStatus(HttpStatus.NO_CONTENT);
        assertThat(changeNickname(token, "{\"nickname\":\"cart왕\"}"))
                .as("대소문자만 바꿀 수 있다").hasStatus(HttpStatus.NO_CONTENT);
        assertThat(changeNickname(token, "{\"nickname\":\"먼저쓴닉네임\"}"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("NICKNAME_DUPLICATED");
        assertThat(changeNickname(token, "{}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");

        assertThat(mvc.get().uri("/api/members/me").header("Authorization", "Bearer " + token))
                .as("실패한 요청은 닉네임을 바꾸지 않는다")
                .hasStatusOk().bodyJson().extractingPath("$.nickname").isEqualTo("cart왕");
    }

    @Test
    void 비속어가_든_닉네임은_가입_변경_확인에서_모두_400_NICKNAME_NOT_ALLOWED_이다() throws Exception {
        signup("clean@bigcart.test", null);
        String token = loginToken("clean@bigcart.test");

        assertThat(signup("dirty@bigcart.test", null, "시1발"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("NICKNAME_NOT_ALLOWED");
        assertThat(changeNickname(token, "{\"nickname\":\"시1발\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("NICKNAME_NOT_ALLOWED");
        assertThat(checkNickname("시1발"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("NICKNAME_NOT_ALLOWED");
    }

    @Test
    void 비밀번호가_72바이트를_넘으면_400_INVALID_INPUT_이다() {
        // 한글은 3바이트라 25자면 75바이트다. BCrypt 는 72바이트까지만 받는다
        assertThat(mvc.post().uri("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"long-pw@bigcart.test\",\"password\":\"" + "가".repeat(25)
                        + "\",\"name\":\"테스트\",\"phone\":\"010-1234-5678\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    @Test
    void 비밀번호가_틀리면_401_INVALID_CREDENTIALS_이다() {
        assertThat(login("minji@bigcart.test", "wrong-password"))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void 이름과_휴대폰_번호로_가린_이메일과_가입일을_찾는다() {
        jdbc.update("INSERT INTO users (email, password_hash, name, phone, role, created_at) "
                + "VALUES ('findme@bigcart.test', 'x', '찾기용', '010-5555-1234', 'CUSTOMER', '2026-12-01 10:00:00')");

        assertThat(post("/api/auth/find-email", "{\"name\":\"찾기용\",\"phone\":\"01055551234\"}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.maskedEmail").isEqualTo("fi***@bigcart.test");
                    json.assertThat().extractingPath("$.joinedAt").isEqualTo("2026-12-01");
                });
    }

    @Test
    void 인증번호를_확인하고_비밀번호를_바꾸면_새_비밀번호로만_로그인된다() throws Exception {
        signup("reset@bigcart.test", null);
        String code = requestResetCode("reset@bigcart.test", "테스트");

        MvcTestResult verified = post("/api/auth/password-reset/verify",
                "{\"email\":\"reset@bigcart.test\",\"code\":\"" + code + "\"}");
        assertThat(verified).hasStatusOk();
        String resetToken = JsonPath.read(verified.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.resetToken");
        String resetBody = "{\"resetToken\":\"" + resetToken + "\",\"newPassword\":\"newpassword456\"}";

        assertThat(post("/api/auth/password-reset", resetBody)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(login("reset@bigcart.test", "newpassword456")).hasStatusOk();
        assertThat(login("reset@bigcart.test", "password123")).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(post("/api/auth/password-reset", resetBody))
                .as("재설정 토큰은 한 번만 쓸 수 있다")
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("VERIFICATION_CODE_EXPIRED");
    }

    @Test
    void 인증번호가_틀리면_400_INVALID_VERIFICATION_CODE_이다() {
        String code = requestResetCode("minji@bigcart.test", "김민지");
        String wrongCode = code.equals("000000") ? "111111" : "000000";

        assertThat(post("/api/auth/password-reset/verify",
                "{\"email\":\"minji@bigcart.test\",\"code\":\"" + wrongCode + "\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_VERIFICATION_CODE");
    }
}
