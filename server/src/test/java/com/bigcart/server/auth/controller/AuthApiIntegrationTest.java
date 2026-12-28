package com.bigcart.server.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.jayway.jsonpath.JsonPath;
import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.auth.service.VerificationCodeSender;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

    MvcTestResult signupWithPhone(String email, String phone) {
        return mvc.post().uri("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"password123\",\"name\":\"테스트\",\"phone\":\"" + phone
                        + "\"}")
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

    /** 다른 접속 주소(IP)에서 온 로그인. 주소를 정하지 않은 요청은 모두 127.0.0.1 에서 온 것으로 보인다. */
    MvcTestResult loginFrom(String clientIp, String email, String password) {
        return mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")
                .with(request -> {
                    request.setRemoteAddr(clientIp);
                    return request;
                })
                .exchange();
    }

    /** body 가 null 이면 본문 없이 보낸다. */
    MvcTestResult logout(String token, String body) {
        var request = mvc.post().uri("/api/auth/logout").header("Authorization", "Bearer " + token);
        return body == null ? request.exchange() : request.contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    MvcTestResult me(String token) {
        return mvc.get().uri("/api/members/me").header("Authorization", "Bearer " + token).exchange();
    }

    String fcmTokenOf(String email) {
        return jdbc.queryForObject("SELECT fcm_token FROM users WHERE email = ?", String.class, email);
    }

    MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    MvcTestResult requestCode(String email, String name) {
        return post("/api/auth/password-reset/code", "{\"email\":\"" + email + "\",\"name\":\"" + name + "\"}");
    }

    /** 인증번호를 요청하고 메일로 나간 인증번호를 돌려준다. */
    String requestResetCode(String email, String name) {
        assertThat(requestCode(email, name))
                .hasStatusOk().bodyJson().extractingPath("$.expiresInSeconds").isEqualTo(180);
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(verificationCodeSender).send(eq(email), code.capture());
        return code.getValue();
    }

    /** 인증번호를 받아 확인하고 새 비밀번호로 바꾼다. */
    void resetPassword(String email, String name, String newPassword) throws Exception {
        String code = requestResetCode(email, name);
        MvcTestResult verified = post("/api/auth/password-reset/verify",
                "{\"email\":\"" + email + "\",\"code\":\"" + code + "\"}");
        assertThat(verified).hasStatusOk();
        String resetToken = JsonPath.read(verified.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.resetToken");
        assertThat(post("/api/auth/password-reset",
                "{\"resetToken\":\"" + resetToken + "\",\"newPassword\":\"" + newPassword + "\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void 가입하고_로그인한_토큰으로_본문_없이_로그아웃하면_FCM_토큰이_지워진다() throws Exception {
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

        assertThat(logout(token, null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(fcmTokenOf("new1@bigcart.test")).as("로그아웃하면 푸시를 받지 않아야 한다").isNull();
    }

    @Test
    void 다른_기기의_FCM_토큰으로_로그아웃하면_저장된_토큰은_그대로이고_같은_토큰이면_지워진다() throws Exception {
        signup("two-phones@bigcart.test", null);
        String token = loginToken("two-phones@bigcart.test");
        // 나중에 로그인한 기기 B 의 토큰이 저장돼 있다
        jdbc.update("UPDATE users SET fcm_token = 'phone-b' WHERE email = 'two-phones@bigcart.test'");

        assertThat(logout(token, "{\"fcmToken\":\"phone-a\"}")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(fcmTokenOf("two-phones@bigcart.test")).as("기기 A 가 로그아웃해도 기기 B 의 푸시는 끊기지 않는다")
                .isEqualTo("phone-b");

        assertThat(logout(token, "{\"fcmToken\":\"phone-b\"}")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(fcmTokenOf("two-phones@bigcart.test")).isNull();
    }

    @Test
    void 푸시_토큰이_없는_기기가_fcmToken_없이_로그아웃하면_다른_기기의_토큰을_그대로_둔다() throws Exception {
        signup("no-fcm-device@bigcart.test", null);
        String token = loginToken("no-fcm-device@bigcart.test");
        jdbc.update("UPDATE users SET fcm_token = 'other-phone' WHERE email = 'no-fcm-device@bigcart.test'");

        for (String body : new String[] {"{}", "{\"fcmToken\":null}", "{\"fcmToken\":\" \"}"}) {
            assertThat(logout(token, body)).as(body).hasStatus(HttpStatus.NO_CONTENT);
            assertThat(fcmTokenOf("no-fcm-device@bigcart.test")).as(body).isEqualTo("other-phone");
        }
    }

    @Test
    void 로그아웃의_fcmToken_이_255자를_넘으면_400_INVALID_INPUT_이다() throws Exception {
        signup("long-fcm@bigcart.test", null);
        String token = loginToken("long-fcm@bigcart.test");

        assertThat(logout(token, "{\"fcmToken\":\"" + "t".repeat(256) + "\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "abc@", " ", ""})
    void 이메일_확인은_이메일_형식이_아니면_400_INVALID_INPUT_이다(String email) {
        assertThat(mvc.get().uri("/api/auth/email-check").param("email", email))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("INVALID_INPUT");
                    json.assertThat().extractingPath("$.message").asString().startsWith("email: ");
                });
    }

    @Test
    void 이메일_확인은_100자를_넘으면_400_INVALID_INPUT_이다() {
        String email = "a".repeat(60) + "@" + "b".repeat(40) + ".test";

        assertThat(mvc.get().uri("/api/auth/email-check").param("email", email))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"없음", "1234", "02-123-4567", "010-1234-567", "010-12345-6789", "+82 10-1234-5678"})
    void 휴대폰_번호_형식이_아니면_가입은_400_INVALID_INPUT_이다(String phone) {
        assertThat(signupWithPhone("bad-phone@bigcart.test", phone))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("INVALID_INPUT");
                    json.assertThat().extractingPath("$.message").isEqualTo("phone: 휴대폰 번호를 숫자 10~11자리로 입력해 주세요.");
                });
        assertThat(mvc.get().uri("/api/auth/email-check").param("email", "bad-phone@bigcart.test"))
                .as("거절된 가입은 회원을 만들지 않는다")
                .hasStatusOk().bodyJson().extractingPath("$.available").isEqualTo(true);
    }

    @Test
    void 휴대폰_번호는_하이픈이나_빈칸이_있어도_없어도_10자리와_11자리를_받는다() {
        String[] phones = {"01012345678", "010-1234-5678", "010 1234 5678", "011-123-4567", "0161234567"};
        for (int i = 0; i < phones.length; i++) {
            assertThat(signupWithPhone("good-phone" + i + "@bigcart.test", phones[i])).as(phones[i])
                    .hasStatus(HttpStatus.CREATED);
        }
    }

    @Test
    void 관리자_역할로는_가입할_수_없다() {
        assertThat(signup("wannabe-admin@bigcart.test", "ADMIN"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("INVALID_INPUT");
                    json.assertThat().extractingPath("$.message").isEqualTo("고객 또는 쇼퍼로만 가입할 수 있어요.");
                });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = 'wannabe-admin@bigcart.test'",
                Integer.class)).isZero();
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
    void 같은_회원에게_5번_틀리면_6번째부터는_맞는_비밀번호도_429_TOO_MANY_REQUESTS_이다() {
        signup("locked@bigcart.test", null);
        for (int i = 1; i <= 5; i++) {
            assertThat(login("locked@bigcart.test", "wrong-password")).as(i + "번째")
                    .hasStatus(HttpStatus.UNAUTHORIZED)
                    .bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
        }

        assertThat(login("locked@bigcart.test", "wrong-password"))
                .hasStatus(HttpStatus.TOO_MANY_REQUESTS)
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("TOO_MANY_REQUESTS");
                    json.assertThat().extractingPath("$.message").isEqualTo("로그인을 여러 번 틀렸어요. 10분 뒤에 다시 시도해 주세요.");
                });
        assertThat(login("locked@bigcart.test", "password123"))
                .as("막힌 동안에는 맞는 비밀번호도 확인하지 않는다")
                .hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(login("Lócked@bigcart.test", "password123"))
                .as("DB 가 같은 이메일로 보는 다른 표기로도 제한을 새로 얻지 못한다")
                .hasStatus(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void 로그인_제한은_접속_주소마다_따로라서_남이_틀려도_회원은_자기_주소에서_로그인된다() {
        signup("victim@bigcart.test", null);
        for (int i = 0; i < 6; i++) {
            loginFrom("198.51.100.9", "victim@bigcart.test", "wrong-password");
        }
        assertThat(loginFrom("198.51.100.9", "victim@bigcart.test", "password123"))
                .hasStatus(HttpStatus.TOO_MANY_REQUESTS);

        assertThat(loginFrom("203.0.113.7", "victim@bigcart.test", "password123")).hasStatusOk();
    }

    @Test
    void 로그인에_성공하면_틀린_횟수가_지워진다() {
        signup("forgetful@bigcart.test", null);
        for (int i = 0; i < 4; i++) {
            assertThat(login("forgetful@bigcart.test", "wrong-password")).hasStatus(HttpStatus.UNAUTHORIZED);
        }
        assertThat(login("forgetful@bigcart.test", "password123")).hasStatusOk();

        for (int i = 1; i <= 5; i++) {
            assertThat(login("forgetful@bigcart.test", "wrong-password")).as("성공한 뒤 " + i + "번째")
                    .hasStatus(HttpStatus.UNAUTHORIZED);
        }
        assertThat(login("forgetful@bigcart.test", "wrong-password")).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void 가입하지_않은_이메일은_여러_번_틀려도_401_INVALID_CREDENTIALS_그대로다() {
        for (int i = 0; i < 7; i++) {
            assertThat(login("nobody@bigcart.test", "wrong-password"))
                    .hasStatus(HttpStatus.UNAUTHORIZED)
                    .bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
        }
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
    void 비밀번호를_재설정하면_전에_받은_로그인_토큰은_401_이고_새로_로그인한_토큰은_통과한다() throws Exception {
        signup("stolen@bigcart.test", null);
        String oldToken = loginToken("stolen@bigcart.test");
        assertThat(me(oldToken)).hasStatusOk();

        resetPassword("stolen@bigcart.test", "테스트", "newpassword456");

        assertThat(me(oldToken))
                .as("비밀번호를 바꾸기 전에 발급한 토큰은 만료 전이어도 받지 않는다")
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        MvcTestResult login = login("stolen@bigcart.test", "newpassword456");
        assertThat(login).hasStatusOk();
        String newToken = JsonPath.read(login.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.accessToken");
        assertThat(me(newToken)).hasStatusOk();
    }

    @Test
    void 악센트만_다른_표기로_인증번호를_요청해도_메일은_가입한_주소로_가고_횟수는_합쳐_센다() {
        signup("accent@bigcart.test", null);

        // DB(utf8mb4_0900_ai_ci)는 아래 표기를 모두 accent@bigcart.test 로 본다
        assertThat(requestCode("áccent@bigcart.test", "테스트")).hasStatusOk();
        assertThat(requestCode("ÀCCENT@bigcart.test", "테스트")).hasStatusOk();
        assertThat(requestCode("accent@bigcart.test", "테스트")).hasStatusOk();
        assertThat(requestCode("äccent@bigcart.test", "테스트"))
                .as("표기를 바꿔도 같은 회원의 10분에 3번 제한에 걸린다")
                .hasStatus(HttpStatus.TOO_MANY_REQUESTS)
                .bodyJson().extractingPath("$.code").isEqualTo("TOO_MANY_REQUESTS");

        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(verificationCodeSender, times(3)).send(eq("accent@bigcart.test"), code.capture());
        // 요청에 쓴 표기와 상관없이 가입한 주소로만 나갔고, 다른 표기로도 그 인증번호를 확인한다
        assertThat(post("/api/auth/password-reset/verify",
                "{\"email\":\"Áccent@bigcart.test\",\"code\":\"" + code.getValue() + "\"}"))
                .hasStatusOk();
    }

    @Test
    void 메일을_보내지_못하면_500_이고_그_요청은_10분에_3번_제한에_세지_않는다() {
        signup("mail-down@bigcart.test", null);
        doThrow(new BusinessException(ErrorCode.INTERNAL_ERROR))
                .when(verificationCodeSender).send(anyString(), anyString());
        for (int i = 1; i <= 4; i++) {
            assertThat(requestCode("mail-down@bigcart.test", "테스트")).as("발송 실패 " + i + "번째")
                    .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                    .bodyJson().extractingPath("$.code").isEqualTo("INTERNAL_ERROR");
        }

        // 메일이 다시 되면 그때부터 3번을 그대로 받는다
        doNothing().when(verificationCodeSender).send(anyString(), anyString());
        for (int i = 1; i <= 3; i++) {
            assertThat(requestCode("mail-down@bigcart.test", "테스트")).as("발송 성공 " + i + "번째").hasStatusOk();
        }
        assertThat(requestCode("mail-down@bigcart.test", "테스트")).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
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
