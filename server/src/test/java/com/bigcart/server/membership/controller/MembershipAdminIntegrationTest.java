package com.bigcart.server.membership.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import com.bigcart.server.admin.config.AdminSessionInterceptor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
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
    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        uploadDir = Files.createTempDirectory("bigcart-uploads");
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
    void 관리자가_승인하면_1년_동안_유효하고_사진은_지워지고_알림이_저장된다() {
        long shopper = insertUser("SHOPPER");
        submit(shopper);
        long membershipId = latestMembershipId(shopper);
        String imageUrl = imageUrl(membershipId);
        assertThat(loginApproved(shopper)).isFalse();

        MockHttpSession admin = adminLogin();
        // 관리자 목록에 보이고, 회원권 사진은 관리자 세션에서만 열린다
        String photoUrl = "/admin/memberships/" + membershipId + "/photo";
        assertThat(mvc.get().uri("/admin/memberships").session(admin))
                .hasStatusOk().bodyText().contains(photoUrl);
        MvcTestResult photo = mvc.get().uri(photoUrl).session(admin).exchange();
        assertThat(photo).hasStatusOk();
        assertThat(TestImages.read(photo.getResponse().getContentAsByteArray())).isNotNull();
        assertThat(mvc.get().uri(photoUrl)).hasStatus3xxRedirection().hasRedirectedUrl("/admin/login");

        assertThat(mvc.post().uri("/admin/memberships/" + membershipId + "/approve").session(admin)
                .param("_csrf", csrf(admin)))
                .hasStatus3xxRedirection();
        assertThat(mvc.get().uri(photoUrl).session(admin)).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(loginApproved(shopper)).isTrue();
        LocalDate approvedOn = jdbc.queryForObject(
                "SELECT DATE(reviewed_at) FROM shopper_membership WHERE id = ?", LocalDate.class, membershipId);
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.validUntil").isEqualTo(approvedOn.plusYears(1).toString());
        });
        assertThat(photoFile(imageUrl)).doesNotExist();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE user_id = ? AND type = 'MEMBERSHIP_RESULT'",
                Integer.class, shopper)).isEqualTo(1);
    }

    @Test
    void 회원권_사진은_관리자_세션_없이_어떤_주소로도_열리지_않는다() {
        long shopper = insertUser("SHOPPER");
        submit(shopper);
        long membershipId = latestMembershipId(shopper);
        String imageUrl = imageUrl(membershipId);
        String fileName = imageUrl.substring("/uploads/membership/".length());

        // 저장 경로를 그대로, 또는 ./ · // · ../ 로 바꿔 써도 세션이 없으면 사진이 내려가지 않아야 한다
        Map<String, Integer> statuses = new LinkedHashMap<>();
        for (String uri : List.of(imageUrl,
                "/uploads/./membership/" + fileName,
                "/uploads//membership/" + fileName,
                "/uploads/door/../membership/" + fileName,
                "/admin/memberships/" + membershipId + "/photo")) {
            statuses.put(uri, mvc.get().uri(uri).exchange().getResponse().getStatus());
        }
        assertThat(statuses).doesNotContainValue(HttpStatus.OK.value());
    }

    @Test
    void 반려하면_사진은_지워지고_사유가_보이고_다시_제출할_수_있다() {
        long shopper = insertUser("SHOPPER");
        submit(shopper);
        long membershipId = latestMembershipId(shopper);
        Path photo = photoFile(imageUrl(membershipId));
        assertThat(photo).exists();

        MockHttpSession admin = adminLogin();
        assertThat(mvc.post().uri("/admin/memberships/" + membershipId + "/reject").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "사진이 흐려요"))
                .hasStatus3xxRedirection();

        assertThat(photo).doesNotExist();
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("REJECTED");
            json.assertThat().extractingPath("$.rejectReason").isEqualTo("사진이 흐려요");
        });
        assertThat(submit(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PENDING");
    }

    @Test
    void 반려_사유는_200자까지_받고_넘으면_반려하지_않는다() {
        long shopper = insertUser("SHOPPER");
        submit(shopper);
        long membershipId = latestMembershipId(shopper);
        Path photo = photoFile(imageUrl(membershipId));
        MockHttpSession admin = adminLogin();

        // 201자 사유는 거절되고 신청은 심사 중 그대로, 사진도 남는다
        assertThat(mvc.post().uri("/admin/memberships/" + membershipId + "/reject").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "가".repeat(201)))
                .hasStatus3xxRedirection().flash().containsKey("error");
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PENDING");
        assertThat(photo).exists();

        // 200자 사유는 반려되고 알림 본문에 사유가 그대로 담긴다
        String reason = "나".repeat(200);
        assertThat(mvc.post().uri("/admin/memberships/" + membershipId + "/reject").session(admin)
                .param("_csrf", csrf(admin)).param("reason", reason))
                .hasStatus3xxRedirection();
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("REJECTED");
            json.assertThat().extractingPath("$.rejectReason").isEqualTo(reason);
        });
        assertThat(jdbc.queryForList(
                "SELECT body FROM notification WHERE user_id = ? AND type = 'MEMBERSHIP_RESULT'",
                String.class, shopper)).singleElement().asString().contains(reason);
    }

    @Test
    void 승인은_1년_뒤_같은_날까지_유효하고_다음_날부터_EXPIRED라_다시_제출해야_한다() {
        long shopper = insertUser("SHOPPER");

        // 정확히 1년 전 오늘(그날 0시) 승인: 오늘 하루는 아직 유효하다
        insertApproved(shopper, "CURDATE() - INTERVAL 1 YEAR");
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("APPROVED");
        assertThat(loginApproved(shopper)).isTrue();
        assertThat(availableOrders(shopper)).hasStatusOk();

        // 그 전날의 마지막 순간에 승인: 어제까지 유효했다
        insertApproved(shopper, "CURDATE() - INTERVAL 1 YEAR - INTERVAL 1 SECOND");
        LocalDate yesterday = jdbc.queryForObject("SELECT CURDATE() - INTERVAL 1 DAY", LocalDate.class);
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("EXPIRED");
            json.assertThat().extractingPath("$.validUntil").isEqualTo(yesterday.toString());
        });
        assertThat(loginApproved(shopper)).isFalse();
        assertThat(availableOrders(shopper))
                .hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson().extractingPath("$.code").isEqualTo("MEMBERSHIP_NOT_APPROVED");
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

    @Test
    void 관리자_목록은_사진_이름_이메일_전화번호를_보여주고_그_밖의_회원_정보는_내보내지_않는다() {
        long shopper = insertUser("SHOPPER");
        long tag = System.nanoTime() % 10_000_000_000L;
        String name = "목록쇼퍼" + tag;
        String phone = "010-" + tag;
        String nickname = "nick" + tag;
        String fcmToken = "fcm-token-" + tag;
        jdbc.update("UPDATE users SET name = ?, phone = ?, nickname = ?, fcm_token = ? WHERE id = ?",
                name, phone, nickname, fcmToken, shopper);
        submit(shopper);
        long membershipId = latestMembershipId(shopper);
        Map<String, Object> user = jdbc.queryForMap("SELECT email, password_hash FROM users WHERE id = ?", shopper);

        List<String> shown = List.of(name, (String) user.get("email"), phone,
                "/admin/memberships/" + membershipId + "/photo");
        List<String> hidden = List.of(nickname, fcmToken, (String) user.get("password_hash"), imageUrl(membershipId));
        assertThat(mvc.get().uri("/admin/memberships").session(adminLogin()))
                .hasStatusOk().bodyText().contains(shown).doesNotContain(hidden);
    }

    @Test
    void 쇼퍼로_가입하고_로그인한_토큰으로_사진을_내면_관리자_목록에_뜨고_승인하면_목록에서_사라지고_approved가_true가_된다()
            throws Exception {
        long tag = System.nanoTime() % 10_000_000_000L;
        String name = "가입쇼퍼" + tag;
        String email = "signup-" + tag + "@bigcart.test";
        // 가입 API 가 받는 휴대폰 번호 형식(010-0000-0000)으로 만든다
        long lastDigits = Math.floorMod(tag, 100_000_000L);
        String phone = String.format("010-%04d-%04d", lastDigits / 10_000, lastDigits % 10_000);
        assertThat(mvc.post().uri("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\",\"name\":\"" + name
                        + "\",\"phone\":\"" + phone + "\",\"role\":\"SHOPPER\"}"))
                .hasStatus(HttpStatus.CREATED);
        String token = JsonPath.read(
                login(email).getResponse().getContentAsString(StandardCharsets.UTF_8), "$.accessToken");

        MockMultipartFile image = new MockMultipartFile("image", "card.jpg", "image/jpeg", TestImages.jpeg());
        assertThat(mvc.post().uri("/api/shoppers/membership").multipart().file(image)
                .header("Authorization", "Bearer " + token))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PENDING");
        assertThat(login(email)).hasStatusOk().bodyJson().extractingPath("$.approved").isEqualTo(false);

        long membershipId = jdbc.queryForObject(
                "SELECT m.id FROM shopper_membership m JOIN users u ON u.id = m.user_id WHERE u.email = ?",
                Long.class, email);
        String photoUrl = "/admin/memberships/" + membershipId + "/photo";
        MockHttpSession admin = adminLogin();
        assertThat(mvc.get().uri("/admin/memberships").session(admin))
                .hasStatusOk().bodyText().contains(name, email, phone, photoUrl);

        assertThat(mvc.post().uri("/admin/memberships/" + membershipId + "/approve").session(admin)
                .param("_csrf", csrf(admin)))
                .hasStatus3xxRedirection();
        assertThat(mvc.get().uri("/admin/memberships").session(admin))
                .hasStatusOk().bodyText().doesNotContain(photoUrl, email);
        assertThat(login(email)).hasStatusOk().bodyJson().extractingPath("$.approved").isEqualTo(true);
        assertThat(mvc.get().uri("/api/shoppers/membership").header("Authorization", "Bearer " + token))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("APPROVED");
    }

    private MvcTestResult submit(long shopper) {
        MockMultipartFile image = new MockMultipartFile("image", "card.jpg", "image/jpeg", TestImages.jpeg());
        return mvc.post().uri("/api/shoppers/membership").multipart().file(image)
                .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult getStatus(long shopper) {
        return mvc.get().uri("/api/shoppers/membership")
                .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult availableOrders(long shopper) {
        return mvc.get().uri("/api/shopper/orders/available")
                .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    /** 승인 시각을 직접 정한 승인 행을 넣는다. reviewedAt 은 DB 시계 기준 SQL 식이다. */
    private void insertApproved(long shopper, String reviewedAt) {
        jdbc.update("INSERT INTO shopper_membership (user_id, card_image_url, status, reviewed_at) "
                + "VALUES (?, '/uploads/membership/none.jpg', 'APPROVED', " + reviewedAt + ")", shopper);
    }

    private String imageUrl(long membershipId) {
        return jdbc.queryForObject(
                "SELECT card_image_url FROM shopper_membership WHERE id = ?", String.class, membershipId);
    }

    /** /uploads/membership/파일명 이 실제로 저장된 파일. */
    private static Path photoFile(String imageUrl) {
        return uploadDir.resolve(imageUrl.substring("/uploads/".length()));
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
        MvcTestResult result = login(email);
        assertThat(result).hasStatusOk();
        return result.getResponse().getContentAsByteArray().length > 0
                && new String(result.getResponse().getContentAsByteArray()).contains("\"approved\":true");
    }

    private MvcTestResult login(String email) {
        return mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}").exchange();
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
