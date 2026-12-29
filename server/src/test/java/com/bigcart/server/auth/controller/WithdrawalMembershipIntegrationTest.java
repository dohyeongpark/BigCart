package com.bigcart.server.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import com.bigcart.server.membership.dto.MembershipRowDto;
import com.bigcart.server.membership.mapper.MembershipMapper;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 쇼퍼가 탈퇴할 때 회원권이 어떻게 되는지 보는 통합 테스트 (실제 MySQL, 임시 업로드 폴더).
 * 탈퇴(auth)가 회원권(membership)의 심사 대기 건을 닫고, 관리자의 승인 회원권 목록에서 탈퇴한 회원이 빠진다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class WithdrawalMembershipIntegrationTest {

    static final String PASSWORD = "password123";
    static final AtomicInteger SEQUENCE = new AtomicInteger();
    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        uploadDir = Files.createTempDirectory("bigcart-uploads-withdraw-membership");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MembershipMapper membershipMapper;

    /** 방금 가입해 로그인한 쇼퍼. */
    record Shopper(long id, String token) {
    }

    @Test
    void 심사_대기_중인_쇼퍼가_탈퇴하면_심사가_닫히고_회원권_사진이_지워진다() throws Exception {
        Shopper shopper = signUpAndLogin();
        assertThat(submitMembership(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PENDING");
        assertThat(photosOf(shopper)).hasSize(1);

        assertThat(withdraw(shopper)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(jdbc.queryForMap("SELECT status, reject_reason FROM shopper_membership WHERE user_id = ?", shopper.id()))
                .containsEntry("status", "REJECTED").containsEntry("reject_reason", "회원 탈퇴");
        assertThat(photosOf(shopper)).isEmpty();
        // 관리자의 승인 대기 목록에도 남지 않는다
        assertThat(pendingUserIds()).doesNotContain(shopper.id());
        // 심사 결과 알림을 남기지 않는다(탈퇴하면서 알림도 지운다)
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE user_id = ?", Integer.class, shopper.id()))
                .isZero();
    }

    @Test
    void 탈퇴가_막히면_심사_대기_건과_사진은_그대로다() throws Exception {
        Shopper shopper = signUpAndLogin();
        assertThat(submitMembership(shopper)).hasStatusOk();

        // 비밀번호가 틀리면 아무것도 바뀌지 않는다
        assertThat(mvc.post().uri("/api/auth/withdraw").header("Authorization", "Bearer " + shopper.token())
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"wrong-password\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(jdbc.queryForObject("SELECT status FROM shopper_membership WHERE user_id = ?", String.class, shopper.id()))
                .isEqualTo("PENDING");
        assertThat(photosOf(shopper)).hasSize(1);
    }

    @Test
    void 승인된_쇼퍼가_탈퇴하면_승인_기록은_남고_관리자의_승인_회원권_목록에서는_빠진다() throws Exception {
        Shopper shopper = signUpAndLogin();
        Shopper other = signUpAndLogin();
        for (Shopper each : List.of(shopper, other)) {
            jdbc.update("INSERT INTO shopper_membership (user_id, card_image_url, status, reviewed_at, valid_until) "
                    + "VALUES (?, '/uploads/membership/none.jpg', 'APPROVED', NOW(), CURDATE() + INTERVAL 1 YEAR)", each.id());
        }
        assertThat(approvedUserIds()).contains(shopper.id(), other.id());

        assertThat(withdraw(shopper)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(approvedUserIds()).contains(other.id()).doesNotContain(shopper.id());
        assertThat(jdbc.queryForObject("SELECT status FROM shopper_membership WHERE user_id = ?", String.class, shopper.id()))
                .isEqualTo("APPROVED");
    }

    // ---- 도우미 ----

    private List<Long> approvedUserIds() {
        return membershipMapper.selectValidApprovals(0, 10_000).stream().map(MembershipRowDto::getUserId).toList();
    }

    private List<Long> pendingUserIds() {
        return membershipMapper.selectPending(0, 10_000).stream().map(MembershipRowDto::getUserId).toList();
    }

    private Shopper signUpAndLogin() throws Exception {
        int n = SEQUENCE.incrementAndGet();
        String email = "withdraw-shopper" + n + "@bigcart.test";
        assertThat(post("/api/auth/signup", "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD
                + "\",\"name\":\"탈퇴쇼퍼" + n + "\",\"phone\":\"" + String.format("010-66%02d-%04d", n, n)
                + "\",\"role\":\"SHOPPER\"}")).hasStatus(HttpStatus.CREATED);
        MvcTestResult loggedIn = post("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}");
        assertThat(loggedIn).hasStatusOk();
        long id = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        String body = new String(loggedIn.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return new Shopper(id, JsonPath.read(body, "$.accessToken"));
    }

    private MvcTestResult submitMembership(Shopper shopper) {
        MockMultipartFile image = new MockMultipartFile("image", "card.jpg", "image/jpeg", TestImages.jpeg());
        return mvc.post().uri("/api/shoppers/membership").multipart().file(image)
                .header("Authorization", "Bearer " + shopper.token()).exchange();
    }

    private MvcTestResult withdraw(Shopper shopper) {
        return mvc.post().uri("/api/auth/withdraw").header("Authorization", "Bearer " + shopper.token())
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + PASSWORD + "\"}").exchange();
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    /** 회원권 사진 폴더에서 이 쇼퍼가 낸 사진 파일. */
    private static List<Path> photosOf(Shopper shopper) throws IOException {
        Path dir = uploadDir.resolve("membership");
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(file -> file.getFileName().toString().startsWith(shopper.id() + "-")).toList();
        }
    }
}
