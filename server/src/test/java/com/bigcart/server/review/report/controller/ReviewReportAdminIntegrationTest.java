package com.bigcart.server.review.report.controller;

import static com.bigcart.server.review.report.controller.ReviewReportTestData.insertReview;
import static com.bigcart.server.review.report.controller.ReviewReportTestData.insertUser;
import static com.bigcart.server.review.report.controller.ReviewReportTestData.productWithoutReviews;
import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.admin.config.AdminSessionInterceptor;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 관리자 웹의 신고된 후기 목록·삭제·기각 통합 테스트 (실제 MySQL).
 * ReviewReportApiIntegrationTest 와 같은 설정이라 같은 DB 를 쓴다. 테스트가 끝나면 남은 신고를 지워 목록을 비운다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class ReviewReportAdminIntegrationTest {

    static final String PASSWORD = "test-password-1";
    static final String LIST = "/admin/reviews/reports";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        registry.add("bigcart.review.report-daily-limit", () -> ReviewReportApiIntegrationTest.DAILY_LIMIT);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @AfterEach
    void 남은_신고를_지운다() {
        jdbc.update("DELETE FROM review_report");
    }

    @Test
    void 목록은_신고_수와_사유와_후기_글과_작성자_표시_이름과_상품을_보여주고_신고한_사람은_내보내지_않는다() {
        long productId = productWithoutReviews(jdbc);
        String productName = jdbc.queryForObject("SELECT name FROM product WHERE id = ?", String.class, productId);
        long author = insertUser(jdbc, "CUSTOMER", "정하늘");
        long reviewId = insertReview(jdbc, author, productId, 1, "<script>alert('x')</script> 광고 문의는 여기로");
        long reporterA = insertUser(jdbc, "CUSTOMER", "신고자가");
        long reporterB = insertUser(jdbc, "CUSTOMER", "신고자나");
        String reporterEmail = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, reporterA);
        report(reporterA, reviewId, "{\"reason\":\"SPAM\",\"detail\":\"광고 링크가 있어요\"}");
        report(reporterB, reviewId, "{\"reason\":\"SPAM\"}");
        report(insertUser(jdbc, "CUSTOMER", "신고자다"), reviewId, "{\"reason\":\"ABUSE\",\"detail\":\"<b>욕설</b>\"}");

        MockHttpSession admin = adminLogin();
        MvcTestResult page = mvc.get().uri(LIST).session(admin).exchange();

        assertThat(page).hasStatusOk().bodyText()
                .contains("처리할 후기 <span>1</span>건", productName, "3건", "광고·도배 2 · 욕설·비방 1", "광고 링크가 있어요")
                // 작성자는 앱 후기 목록과 같은 가린 이름으로만 보인다
                .contains("정○○").doesNotContain("정하늘")
                // 후기 글과 신고 설명은 글자로만 그린다
                .contains("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; 광고 문의는 여기로", "&lt;b&gt;욕설&lt;/b&gt;")
                .doesNotContain("<script>alert", "<b>욕설")
                .doesNotContain("신고자가", "신고자나", reporterEmail);
        // 회원권 화면에서 넘어오는 길이 있다
        assertThat(mvc.get().uri("/admin/memberships").session(admin)).hasStatusOk().bodyText().contains(LIST);
    }

    @Test
    void 관리자_세션이_없으면_로그인_화면으로_가고_CSRF_토큰이_없으면_지우지_못한다() {
        long reviewId = insertReview(jdbc, insertUser(jdbc, "CUSTOMER", "작성자"), productWithoutReviews(jdbc), 1, "지우면 안 되는 글");
        report(insertUser(jdbc, "CUSTOMER", "신고자"), reviewId, "{\"reason\":\"SPAM\"}");

        assertThat(mvc.get().uri(LIST)).hasStatus3xxRedirection().hasRedirectedUrl("/admin/login");
        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/delete").param("reason", "광고"))
                .hasStatus3xxRedirection().hasRedirectedUrl("/admin/login");
        // 고객의 앱 로그인(개발용 헤더 포함)은 관리자 세션이 아니다
        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/delete").param("reason", "광고")
                .header("X-User-Id", 2).header("X-User-Role", "ADMIN"))
                .hasStatus3xxRedirection().hasRedirectedUrl("/admin/login");
        MockHttpSession admin = adminLogin();
        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/delete").session(admin).param("reason", "광고"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/dismiss").session(admin))
                .hasStatus(HttpStatus.FORBIDDEN);

        assertThat(reviewExists(reviewId)).isTrue();
        assertThat(openReports(reviewId)).isEqualTo(1);
    }

    @Test
    void 후기를_지우면_평점이_다시_계산되고_사유가_기록되고_작성자에게_알림이_가고_목록에서_사라진다() {
        long productId = productWithoutReviews(jdbc);
        long author = insertUser(jdbc, "CUSTOMER", "작성자");
        insertReview(jdbc, insertUser(jdbc, "CUSTOMER", "다른 작성자"), productId, 5, "좋아요");
        long reviewId = insertReview(jdbc, author, productId, 1, "욕설이 든 글");
        assertProductStats(productId, 3.0, 2);
        report(insertUser(jdbc, "CUSTOMER", "신고자가"), reviewId, "{\"reason\":\"ABUSE\"}");
        report(insertUser(jdbc, "CUSTOMER", "신고자나"), reviewId, "{\"reason\":\"ABUSE\"}");
        MockHttpSession admin = adminLogin();
        long adminId = (Long) admin.getAttribute(AdminSessionInterceptor.ADMIN_ID);

        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/delete").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "  욕설이 들어 있어요 ").param("page", "1"))
                .hasStatus3xxRedirection().hasRedirectedUrl(LIST + "?page=1").flash().containsKey("message");

        assertThat(reviewExists(reviewId)).isFalse();
        assertProductStats(productId, 5.0, 1);
        assertThat(jdbc.queryForMap("SELECT * FROM review_removal WHERE review_id = ?", reviewId))
                .containsEntry("product_id", productId).containsEntry("user_id", author)
                .containsEntry("rating", 1).containsEntry("content", "욕설이 든 글")
                .containsEntry("report_count", 2).containsEntry("reason", "욕설이 들어 있어요")
                .containsEntry("removed_by", adminId);
        Map<String, Object> notice = jdbc.queryForMap(
                "SELECT title, body, order_id FROM notification WHERE user_id = ? AND type = 'REVIEW_REMOVED'", author);
        assertThat(notice).containsEntry("title", "작성하신 후기가 삭제됐어요").containsEntry("order_id", null);
        assertThat((String) notice.get("body")).endsWith(" 후기 · 사유: 욕설이 들어 있어요");
        // 작성자의 알림함 API 로도 보인다
        assertThat(mvc.get().uri("/api/notifications").header("X-User-Id", author).header("X-User-Role", "CUSTOMER"))
                .hasStatusOk().bodyJson().extractingPath("$[0].type").isEqualTo("REVIEW_REMOVED");
        // 신고는 후기와 함께 지워지고 목록에서 빠진다
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM review_report WHERE review_id = ?", Integer.class, reviewId))
                .isZero();
        assertThat(mvc.get().uri(LIST).session(admin)).hasStatusOk().bodyText().contains("처리할 신고가 없어요.");

        // 이미 지운 후기를 다시 지우려 하면 오류로 알려 준다
        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/delete").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "다시"))
                .hasStatus3xxRedirection().flash().containsKey("error");
    }

    @Test
    void 삭제_사유가_없거나_200자를_넘거나_줄바꿈이_있으면_지우지_않는다() {
        long reviewId = insertReview(jdbc, insertUser(jdbc, "CUSTOMER", "작성자"), productWithoutReviews(jdbc), 2, "남아야 하는 글");
        report(insertUser(jdbc, "CUSTOMER", "신고자"), reviewId, "{\"reason\":\"SPAM\"}");
        MockHttpSession admin = adminLogin();

        for (String reason : new String[]{"", "   ", "가".repeat(201), "첫 줄\n둘째 줄"}) {
            assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/delete").session(admin)
                    .param("_csrf", csrf(admin)).param("reason", reason)).as(reason)
                    .hasStatus3xxRedirection().flash().containsKey("error");
        }
        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/delete").session(admin).param("_csrf", csrf(admin)))
                .hasStatus3xxRedirection().flash().containsKey("error");
        assertThat(reviewExists(reviewId)).isTrue();

        // 200자 사유는 받고, 알림 본문(255자)에 사유가 그대로 담긴다
        String reason = "나".repeat(200);
        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/delete").session(admin)
                .param("_csrf", csrf(admin)).param("reason", reason))
                .hasStatus3xxRedirection().flash().containsKey("message");
        assertThat(jdbc.queryForObject("SELECT body FROM notification WHERE type = 'REVIEW_REMOVED' AND body LIKE ?",
                String.class, "%" + reason)).hasSizeLessThanOrEqualTo(255);
    }

    @Test
    void 기각하면_후기는_남고_목록에서_빠지며_같은_사람은_다시_신고하지_못하고_다른_사람이_신고하면_다시_뜬다() {
        long productId = productWithoutReviews(jdbc);
        long reviewId = insertReview(jdbc, insertUser(jdbc, "CUSTOMER", "작성자"), productId, 2, "기대보다 별로였어요");
        long reporter = insertUser(jdbc, "CUSTOMER", "신고자");
        report(reporter, reviewId, "{\"reason\":\"FALSE_INFO\"}");
        MockHttpSession admin = adminLogin();
        long adminId = (Long) admin.getAttribute(AdminSessionInterceptor.ADMIN_ID);

        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/dismiss").session(admin).param("_csrf", csrf(admin)))
                .hasStatus3xxRedirection().flash().containsKey("message");

        assertThat(reviewExists(reviewId)).isTrue();
        assertProductStats(productId, 2.0, 1);
        assertThat(jdbc.queryForMap("SELECT status, resolved_by, resolved_at IS NOT NULL AS resolved "
                + "FROM review_report WHERE review_id = ?", reviewId))
                .containsEntry("status", "DISMISSED").containsEntry("resolved_by", adminId).containsEntry("resolved", 1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE type = 'REVIEW_REMOVED' AND user_id = "
                + "(SELECT user_id FROM review WHERE id = ?)", Integer.class, reviewId)).isZero();
        assertThat(mvc.get().uri(LIST).session(admin)).hasStatusOk().bodyText().doesNotContain("기대보다 별로였어요");
        // 닫을 신고가 없으면 오류로 알려 준다
        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/dismiss").session(admin).param("_csrf", csrf(admin)))
                .hasStatus3xxRedirection().flash().containsKey("error");

        assertThat(post(reporter, reviewId, "{\"reason\":\"SPAM\"}")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("REVIEW_ALREADY_REPORTED");
        report(insertUser(jdbc, "CUSTOMER", "다른 신고자"), reviewId, "{\"reason\":\"SPAM\"}");
        // 기각한 신고는 세지 않고 새 신고만 센다
        assertThat(mvc.get().uri(LIST).session(admin)).hasStatusOk().bodyText()
                .contains("기대보다 별로였어요", "1건", "광고·도배 1").doesNotContain("사실과 다른 내용");
    }

    @Test
    void 탈퇴한_회원의_후기도_지울_수_있고_그_회원에게는_알림을_보내지_않는다() {
        long productId = productWithoutReviews(jdbc);
        long author = insertUser(jdbc, "CUSTOMER", "탈퇴한 회원");
        jdbc.update("UPDATE users SET withdrawn_at = NOW() WHERE id = ?", author);
        long reviewId = insertReview(jdbc, author, productId, 1, "탈퇴한 회원이 남긴 광고");
        report(insertUser(jdbc, "CUSTOMER", "신고자"), reviewId, "{\"reason\":\"SPAM\"}");
        MockHttpSession admin = adminLogin();
        assertThat(mvc.get().uri(LIST).session(admin)).hasStatusOk().bodyText().contains("탈퇴한 회원이 남긴 광고");

        assertThat(mvc.post().uri("/admin/reviews/" + reviewId + "/delete").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "광고"))
                .hasStatus3xxRedirection().flash().containsKey("message");

        assertThat(reviewExists(reviewId)).isFalse();
        // 후기가 하나도 남지 않은 상품은 후기 수 0, 평점 0 으로 돌아간다
        assertThat(jdbc.queryForMap("SELECT review_count, rating_avg FROM product WHERE id = ?", productId))
                .containsEntry("review_count", 0).containsEntry("rating_avg", new java.math.BigDecimal("0.0"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM review_removal WHERE review_id = ?", Integer.class, reviewId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE user_id = ?", Integer.class, author))
                .isZero();
    }

    @Test
    void 목록은_신고가_많은_후기부터_20건씩_넘긴다() {
        long productId = productWithoutReviews(jdbc);
        long author = insertUser(jdbc, "CUSTOMER", "작성자");
        long reporter = insertUser(jdbc, "CUSTOMER", "신고자");
        long most = 0;
        for (int i = 1; i <= 21; i++) {
            long reviewId = insertReview(jdbc, author, productId, 3, "신고된 후기 " + i + "번");
            // 하루 상한과 상관없이 목록만 보려고 신고 행을 바로 넣는다
            jdbc.update("INSERT INTO review_report (review_id, reporter_id, reason) VALUES (?, ?, 'SPAM')", reviewId, reporter);
            most = reviewId;
        }
        jdbc.update("INSERT INTO review_report (review_id, reporter_id, reason) VALUES (?, ?, 'ABUSE')",
                most, insertUser(jdbc, "CUSTOMER", "다른 신고자"));
        MockHttpSession admin = adminLogin();

        MvcTestResult first = mvc.get().uri(LIST).session(admin).exchange();
        assertThat(first).hasStatusOk().bodyText()
                .contains("처리할 후기 <span>21</span>건", LIST + "?page=2").doesNotContain("신고된 후기 20번");
        String firstBody = body(first);
        // 신고 2건인 마지막 후기가 맨 위, 그다음은 먼저 신고된 순
        assertThat(firstBody.indexOf("신고된 후기 21번")).isPositive().isLessThan(firstBody.indexOf("신고된 후기 1번"));
        assertThat(firstBody.split("<tr>", -1)).hasSize(1 + 1 + 20);

        MvcTestResult second = mvc.get().uri(LIST + "?page=2").session(admin).exchange();
        assertThat(second).hasStatusOk().bodyText()
                .contains("신고된 후기 20번", LIST + "?page=1").doesNotContain(LIST + "?page=3", "신고된 후기 19번");
        // 범위를 벗어난 쪽 번호도 오류 없이 연다
        assertThat(mvc.get().uri(LIST + "?page=0").session(admin)).hasStatusOk();
        assertThat(mvc.get().uri(LIST + "?page=999999").session(admin)).hasStatusOk().bodyText().contains("처리할 신고가 없어요.");
    }

    // ---- 도우미 ----

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private void report(long userId, long reviewId, String body) {
        assertThat(post(userId, reviewId, body)).hasStatus(HttpStatus.NO_CONTENT);
    }

    private MvcTestResult post(long userId, long reviewId, String body) {
        return mvc.post().uri("/api/reviews/" + reviewId + "/reports")
                .header("X-User-Id", userId).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private boolean reviewExists(long reviewId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM review WHERE id = ?", Integer.class, reviewId) == 1;
    }

    private int openReports(long reviewId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM review_report WHERE review_id = ? AND status = 'OPEN'",
                Integer.class, reviewId);
    }

    private void assertProductStats(long productId, double rating, int reviewCount) {
        assertThat(mvc.get().uri("/api/products/" + productId))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.rating").isEqualTo(rating);
                    json.assertThat().extractingPath("$.reviewCount").isEqualTo(reviewCount);
                });
    }

    private MockHttpSession adminLogin() {
        long adminId = insertUser(jdbc, "ADMIN", "관리자");
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?", passwordEncoder.encode(PASSWORD), adminId);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, adminId);
        MvcTestResult result = mvc.post().uri("/admin/login").param("email", email).param("password", PASSWORD)
                .exchange();
        assertThat(result).hasStatus3xxRedirection().hasRedirectedUrl("/admin/memberships");
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private static String csrf(MockHttpSession session) {
        return (String) session.getAttribute(AdminSessionInterceptor.CSRF_TOKEN);
    }
}
