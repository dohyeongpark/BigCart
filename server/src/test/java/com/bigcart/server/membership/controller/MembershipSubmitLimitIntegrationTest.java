package com.bigcart.server.membership.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import com.bigcart.server.admin.config.AdminSessionInterceptor;
import com.bigcart.server.membership.service.MembershipService;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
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
 * 회원권 사진이 쌓이는 양을 막는 것들의 통합 테스트 (실제 MySQL):
 * 사진 다시 만들기, 전체 심사 대기 상한, 관리자 대기 목록 나누기, 남은 사진 치우기.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class MembershipSubmitLimitIntegrationTest {

    static final String PASSWORD = "test-password-1";
    /** application.properties 의 bigcart.membership.max-pending 기본값. */
    static final int MAX_PENDING = 500;
    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        uploadDir = Files.createTempDirectory("bigcart-uploads-limit");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    MembershipService membershipService;

    @Test
    void 사진이_아닌_내용은_Content_Type이_사진이어도_받지_않고_파일도_남기지_않는다() throws IOException {
        long shopper = insertUser("SHOPPER");
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);

        assertThat(submit(shopper, "image/jpeg", html)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        assertThat(submit(shopper, "image/svg+xml", html)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(submit(shopper, "image/jpeg", new byte[0])).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(rowCount(shopper)).isZero();
        assertThat(filesOf(shopper)).isEmpty();
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isNull();
    }

    @Test
    void 큰_PNG를_내도_긴_변_1600인_JPEG로_다시_만들어_저장하고_관리자에게_JPEG로_내려간다() throws IOException {
        long shopper = insertUser("SHOPPER");

        // Content-Type 은 믿지 않는다: 틀리게 적어도 내용이 사진이면 받는다
        assertThat(submit(shopper, "application/octet-stream", TestImages.png(3200, 1200))).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("PENDING");

        List<Path> files = filesOf(shopper);
        assertThat(files).singleElement().satisfies(file -> assertThat(file.getFileName().toString()).endsWith(".jpg"));
        byte[] stored = Files.readAllBytes(files.get(0));
        assertThat(stored).startsWith(0xFF, 0xD8, 0xFF);
        BufferedImage image = TestImages.read(stored);
        assertThat(image.getWidth()).isEqualTo(1600);
        assertThat(image.getHeight()).isEqualTo(600);

        MockHttpSession admin = adminLogin();
        MvcTestResult photo = mvc.get().uri("/admin/memberships/" + latestMembershipId(shopper) + "/photo")
                .session(admin).exchange();
        assertThat(photo).hasStatusOk().hasContentType("image/jpeg");
        assertThat(photo.getResponse().getContentAsByteArray()).isEqualTo(stored);
    }

    @Test
    void 전체_심사_대기가_상한에_닿으면_새_사진을_받지_않고_자리가_나면_다시_받는다() throws IOException {
        long filler = insertUser("SHOPPER");
        long shopper = insertUser("SHOPPER");
        int pending = jdbc.queryForObject("SELECT COUNT(*) FROM shopper_membership WHERE status = 'PENDING'",
                Integer.class);
        insertPending(filler, MAX_PENDING - pending);

        assertThat(submit(shopper, "image/jpeg", TestImages.jpeg())).hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("MEMBERSHIP_REVIEW_BUSY");
                    json.assertThat().extractingPath("$.message").asString().contains("나중에 다시");
                });
        assertThat(rowCount(shopper)).isZero();
        assertThat(filesOf(shopper)).isEmpty();

        // 한 건이 처리돼 자리가 나면 받는다
        jdbc.update("DELETE FROM shopper_membership WHERE user_id = ? LIMIT 1", filler);
        assertThat(submit(shopper, "image/jpeg", TestImages.jpeg())).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("PENDING");

        jdbc.update("DELETE FROM shopper_membership WHERE user_id = ?", filler);
    }

    @Test
    void 승인_대기_목록은_20건씩_나누고_먼저_낸_것부터_보여_준다() {
        MockHttpSession admin = adminLogin();
        long filler = insertUser("SHOPPER");
        insertPending(filler, 45);
        int total = jdbc.queryForObject("SELECT COUNT(*) FROM shopper_membership WHERE status = 'PENDING'",
                Integer.class);
        List<Long> ordered = jdbc.queryForList(
                "SELECT id FROM shopper_membership WHERE status = 'PENDING' ORDER BY submitted_at, id", Long.class);

        String page1 = body(mvc.get().uri("/admin/memberships").session(admin).exchange());
        assertThat(count(page1, "<img ")).isEqualTo(20);
        assertThat(page1).contains("전체 승인 대기 <span>" + total + "</span>건", "/admin/memberships?page=2")
                .doesNotContain("page=0");
        assertThat(photoIds(page1)).containsExactlyElementsOf(ordered.subList(0, 20));

        String page2 = body(mvc.get().uri("/admin/memberships?page=2").session(admin).exchange());
        assertThat(photoIds(page2)).containsExactlyElementsOf(ordered.subList(20, 40));
        assertThat(page2).contains("/admin/memberships?page=1", "/admin/memberships?page=3");

        // 마지막 쪽에는 다음이 없고, 그 뒤 쪽은 비어 있다
        int lastPage = (total + 19) / 20;
        String last = body(mvc.get().uri("/admin/memberships?page=" + lastPage).session(admin).exchange());
        assertThat(photoIds(last)).containsExactlyElementsOf(ordered.subList((lastPage - 1) * 20, total));
        assertThat(last).doesNotContain("page=" + (lastPage + 1));
        assertThat(body(mvc.get().uri("/admin/memberships?page=" + (lastPage + 1)).session(admin).exchange()))
                .contains("승인 대기 중인 신청이 없어요.");

        // 쪽 번호가 0 이하이거나 터무니없이 커도 오류가 나지 않는다
        assertThat(photoIds(body(mvc.get().uri("/admin/memberships?page=0").session(admin).exchange())))
                .containsExactlyElementsOf(ordered.subList(0, 20));
        assertThat(mvc.get().uri("/admin/memberships?page=2147483647").session(admin)).hasStatusOk();

        jdbc.update("DELETE FROM shopper_membership WHERE user_id = ?", filler);
    }

    @Test
    void 저장이_실패해_롤백되면_사진_파일을_남기지_않는다() throws IOException {
        // 없는 회원 번호: 사진을 저장한 뒤 INSERT 가 외래 키에 걸려 실패한다
        long missing = 987_654_321L;

        assertThat(submit(missing, "image/jpeg", TestImages.jpeg())).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);

        assertThat(rowCount(missing)).isZero();
        assertThat(filesOf(missing)).isEmpty();
    }

    @Test
    void 정리_작업은_심사_대기_행이_가리키지_않는_오래된_사진만_지운다() throws IOException {
        long pendingShopper = insertUser("SHOPPER");
        submit(pendingShopper, "image/jpeg", TestImages.jpeg());
        Path pendingPhoto = filesOf(pendingShopper).get(0);
        // 심사가 끝났는데 삭제가 실패해 남은 사진
        long reviewedShopper = insertUser("SHOPPER");
        submit(reviewedShopper, "image/jpeg", TestImages.jpeg());
        Path reviewedPhoto = filesOf(reviewedShopper).get(0);
        jdbc.update("UPDATE shopper_membership SET status = 'REJECTED', reject_reason = '테스트', reviewed_at = NOW() "
                + "WHERE user_id = ?", reviewedShopper);
        // 행이 없는 사진 둘: 오래된 것과 방금 저장한 것(아직 커밋되지 않은 제출일 수 있다)
        Path dir = uploadDir.resolve("membership");
        Path oldOrphan = Files.write(dir.resolve("0-old-orphan.jpg"), TestImages.jpeg());
        Path newOrphan = Files.write(dir.resolve("0-new-orphan.jpg"), TestImages.jpeg());
        FileTime twoHoursAgo = FileTime.from(Instant.now().minus(2, ChronoUnit.HOURS));
        for (Path file : List.of(pendingPhoto, reviewedPhoto, oldOrphan)) {
            Files.setLastModifiedTime(file, twoHoursAgo);
        }

        int deleted = membershipService.cleanUpPhotos();

        assertThat(deleted).isGreaterThanOrEqualTo(2);
        assertThat(oldOrphan).doesNotExist();
        assertThat(reviewedPhoto).doesNotExist();
        assertThat(pendingPhoto).exists();
        assertThat(newOrphan).exists();
        // 심사 대기 사진은 관리자가 그대로 볼 수 있다
        MockHttpSession admin = adminLogin();
        assertThat(mvc.get().uri("/admin/memberships/" + latestMembershipId(pendingShopper) + "/photo").session(admin))
                .hasStatusOk();

        Files.delete(newOrphan);
    }

    @Test
    void 탈퇴하는_회원의_심사_대기_건은_닫고_사진을_지우며_승인된_회원권은_건드리지_않는다() throws IOException {
        long shopper = insertUser("SHOPPER");
        submit(shopper, "image/jpeg", TestImages.jpeg());
        Path photo = filesOf(shopper).get(0);
        long approvedShopper = insertUser("SHOPPER");
        jdbc.update("INSERT INTO shopper_membership (user_id, card_image_url, status, reviewed_at, valid_until) "
                + "VALUES (?, '/uploads/membership/none.jpg', 'APPROVED', NOW(), CURDATE() + INTERVAL 1 YEAR)",
                approvedShopper);

        assertThat(membershipService.closePendingForWithdrawal(shopper)).isEqualTo(1);
        assertThat(membershipService.closePendingForWithdrawal(approvedShopper)).isZero();
        assertThat(membershipService.closePendingForWithdrawal(shopper)).isZero();

        assertThat(photo).doesNotExist();
        assertThat(jdbc.queryForMap("SELECT status, reject_reason FROM shopper_membership WHERE user_id = ?", shopper))
                .containsEntry("status", "REJECTED").containsEntry("reject_reason", "회원 탈퇴");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE user_id = ?", Integer.class, shopper))
                .isZero();
        assertThat(membershipService.isApproved(approvedShopper)).isTrue();
    }

    // ---- 도우미 ----

    private MvcTestResult submit(long shopper, String contentType, byte[] bytes) {
        MockMultipartFile image = new MockMultipartFile("image", "card.jpg", contentType, bytes);
        return mvc.post().uri("/api/shoppers/membership").multipart().file(image)
                .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult getStatus(long shopper) {
        return mvc.get().uri("/api/shoppers/membership")
                .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    /** 한 회원 앞으로 심사 대기 행을 여러 개 넣는다(전체 건수를 채우는 용도. 실제로는 쇼퍼마다 하나뿐이다). */
    private void insertPending(long userId, int count) {
        jdbc.batchUpdate("INSERT INTO shopper_membership (user_id, card_image_url, status) VALUES (?, ?, 'PENDING')",
                java.util.stream.IntStream.range(0, count)
                        .mapToObj(i -> new Object[] {userId, "/uploads/membership/filler-" + userId + "-" + i + ".jpg"})
                        .toList());
    }

    /** 회원권 사진 폴더에서 이 쇼퍼가 낸 사진 파일. */
    private static List<Path> filesOf(long shopper) throws IOException {
        Path dir = uploadDir.resolve("membership");
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(file -> file.getFileName().toString().startsWith(shopper + "-")).toList();
        }
    }

    /** 관리자 목록 화면에 나온 사진 주소의 신청 번호(나온 순서대로). */
    private static List<Long> photoIds(String page) {
        return java.util.regex.Pattern.compile("<img src=\"/admin/memberships/(\\d+)/photo\"").matcher(page)
                .results().map(match -> Long.parseLong(match.group(1))).toList();
    }

    private int rowCount(long userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM shopper_membership WHERE user_id = ?", Integer.class, userId);
    }

    private static String body(MvcTestResult result) {
        assertThat(result).hasStatusOk();
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static int count(String text, String part) {
        return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }

    private MockHttpSession adminLogin() {
        long adminId = insertUser("ADMIN");
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, adminId);
        MvcTestResult result = mvc.post().uri("/admin/login").param("email", email).param("password", PASSWORD)
                .exchange();
        assertThat(result).hasStatus3xxRedirection().hasRedirectedUrl("/admin/memberships");
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    static String csrf(MockHttpSession session) {
        return (String) session.getAttribute(AdminSessionInterceptor.CSRF_TOKEN);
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
