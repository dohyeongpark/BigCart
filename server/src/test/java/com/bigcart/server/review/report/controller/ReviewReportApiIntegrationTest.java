package com.bigcart.server.review.report.controller;

import static com.bigcart.server.review.report.controller.ReviewReportTestData.insertReview;
import static com.bigcart.server.review.report.controller.ReviewReportTestData.insertUser;
import static com.bigcart.server.review.report.controller.ReviewReportTestData.productWithoutReviews;
import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 후기 신고 API 통합 테스트 (실제 MySQL). 하루 상한은 3건으로 낮춰 확인한다.
 * 테스트마다 회원과 후기를 새로 만들어 시드 후기와 다른 테스트의 신고 수에 영향을 주지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class ReviewReportApiIntegrationTest {

    static final int DAILY_LIMIT = 3;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        registry.add("bigcart.review.report-daily-limit", () -> DAILY_LIMIT);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 신고하면_기록되고_후기는_그대로_보이며_같은_후기를_다시_신고하면_REVIEW_ALREADY_REPORTED다() {
        long productId = productWithoutReviews(jdbc);
        long reviewId = insertReview(jdbc, insertUser(jdbc, "CUSTOMER", "작성자"), productId, 1, "광고 글 https://example.test");
        long reporter = insertUser(jdbc, "CUSTOMER", "신고자");

        assertThat(report(reporter, "CUSTOMER", reviewId, "{\"reason\":\"SPAM\",\"detail\":\"  같은 글을 여러 번 올려요 \"}"))
                .hasStatus(HttpStatus.NO_CONTENT);

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT reporter_id, reason, detail, status FROM review_report WHERE review_id = ?", reviewId);
        assertThat(row).containsEntry("reporter_id", reporter).containsEntry("reason", "SPAM")
                .containsEntry("detail", "같은 글을 여러 번 올려요").containsEntry("status", "OPEN");
        // 신고만으로는 후기가 내려가지 않고, 목록 응답에 신고 여부나 신고한 사람이 나가지 않는다
        MvcTestResult list = mvc.get().uri("/api/products/" + productId + "/reviews").exchange();
        assertThat(list).hasStatusOk().bodyJson().extractingPath("$.content[0].id").isEqualTo((int) reviewId);
        assertThat(list).bodyText().doesNotContain("report", "신고자");

        assertThat(report(reporter, "CUSTOMER", reviewId, "{\"reason\":\"ABUSE\"}"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("REVIEW_ALREADY_REPORTED");
        assertThat(reportCount(reviewId)).isEqualTo(1);
    }

    @Test
    void 내_후기와_없는_후기는_신고할_수_없고_로그인하지_않으면_401이다() {
        long author = insertUser(jdbc, "CUSTOMER", "작성자");
        long reviewId = insertReview(jdbc, author, productWithoutReviews(jdbc), 5, "맛있어요");

        assertThat(report(author, "CUSTOMER", reviewId, "{\"reason\":\"SPAM\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("REVIEW_REPORT_OWN");
        assertThat(report(insertUser(jdbc, "CUSTOMER", "신고자"), "CUSTOMER", 999_999_999L, "{\"reason\":\"SPAM\"}"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
        assertThat(mvc.post().uri("/api/reviews/" + reviewId + "/reports")
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"SPAM\"}"))
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(reportCount(reviewId)).isZero();
    }

    @Test
    void 쇼퍼도_신고할_수_있고_탈퇴한_회원의_요청은_받지_않는다() {
        long reviewId = insertReview(jdbc, insertUser(jdbc, "CUSTOMER", "작성자"), productWithoutReviews(jdbc), 2, "별로예요");
        long shopper = insertUser(jdbc, "SHOPPER", "쇼퍼");
        long withdrawn = insertUser(jdbc, "CUSTOMER", "탈퇴한 회원");
        jdbc.update("UPDATE users SET withdrawn_at = NOW() WHERE id = ?", withdrawn);

        assertThat(report(shopper, "SHOPPER", reviewId, "{\"reason\":\"IRRELEVANT\"}")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(report(withdrawn, "CUSTOMER", reviewId, "{\"reason\":\"IRRELEVANT\"}"))
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(reportCount(reviewId)).isEqualTo(1);
    }

    @Test
    void 사유가_없거나_모르는_사유거나_기타인데_설명이_없거나_설명에_줄바꿈이_있으면_INVALID_INPUT이다() {
        long reviewId = insertReview(jdbc, insertUser(jdbc, "CUSTOMER", "작성자"), productWithoutReviews(jdbc), 3, "보통이에요");
        long reporter = insertUser(jdbc, "CUSTOMER", "신고자");

        for (String body : new String[]{
                "{}",
                "{\"reason\":\"NOT_A_REASON\"}",
                "{\"reason\":\"OTHER\"}",
                "{\"reason\":\"OTHER\",\"detail\":\"   \"}",
                "{\"reason\":\"SPAM\",\"detail\":\"첫 줄\\n둘째 줄\"}",
                "{\"reason\":\"SPAM\",\"detail\":\"보이지 않는\\u200B글자\"}",
                "{\"reason\":\"SPAM\",\"detail\":\"" + "가".repeat(201) + "\"}"}) {
            assertThat(report(reporter, "CUSTOMER", reviewId, body)).as(body)
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        }
        assertThat(reportCount(reviewId)).isZero();

        assertThat(report(reporter, "CUSTOMER", reviewId, "{\"reason\":\"OTHER\",\"detail\":\"다른 상품 이야기예요\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void 최근_24시간_신고가_상한에_닿으면_REVIEW_REPORT_LIMIT_EXCEEDED이고_시간이_지나면_다시_된다() {
        long author = insertUser(jdbc, "CUSTOMER", "작성자");
        long productId = productWithoutReviews(jdbc);
        long reporter = insertUser(jdbc, "CUSTOMER", "신고자");
        long[] reviews = new long[DAILY_LIMIT + 1];
        for (int i = 0; i < reviews.length; i++) {
            reviews[i] = insertReview(jdbc, author, productId, 3, "후기 " + i);
        }
        for (int i = 0; i < DAILY_LIMIT; i++) {
            assertThat(report(reporter, "CUSTOMER", reviews[i], "{\"reason\":\"SPAM\"}")).as(i + "번째")
                    .hasStatus(HttpStatus.NO_CONTENT);
        }

        assertThat(report(reporter, "CUSTOMER", reviews[DAILY_LIMIT], "{\"reason\":\"SPAM\"}"))
                .hasStatus(HttpStatus.TOO_MANY_REQUESTS)
                .bodyJson().extractingPath("$.code").isEqualTo("REVIEW_REPORT_LIMIT_EXCEEDED");
        // 이미 신고한 후기는 상한에 닿은 뒤에도 "이미 신고했다"고 답한다
        assertThat(report(reporter, "CUSTOMER", reviews[0], "{\"reason\":\"SPAM\"}"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("REVIEW_ALREADY_REPORTED");
        // 다른 회원의 상한은 따로 센다
        assertThat(report(insertUser(jdbc, "CUSTOMER", "다른 신고자"), "CUSTOMER", reviews[DAILY_LIMIT],
                "{\"reason\":\"SPAM\"}")).hasStatus(HttpStatus.NO_CONTENT);

        // 가장 오래된 신고가 24시간을 넘기면 한 건을 더 할 수 있다
        jdbc.update("UPDATE review_report SET created_at = NOW() - INTERVAL 25 HOUR WHERE review_id = ? AND reporter_id = ?",
                reviews[0], reporter);
        assertThat(report(reporter, "CUSTOMER", reviews[DAILY_LIMIT], "{\"reason\":\"SPAM\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void 동시에_신고해도_하루_상한을_넘지_않고_같은_후기는_한_번만_기록된다() throws Exception {
        long author = insertUser(jdbc, "CUSTOMER", "작성자");
        long productId = productWithoutReviews(jdbc);
        long reporter = insertUser(jdbc, "CUSTOMER", "신고자");
        int requests = DAILY_LIMIT + 4;
        List<Long> reviews = new ArrayList<>();
        for (int i = 0; i < requests; i++) {
            reviews.add(insertReview(jdbc, author, productId, 3, "동시 신고 후기 " + i));
        }

        // 서로 다른 후기를 한꺼번에 신고한다: 상한만큼만 받는다
        List<Integer> statuses = together(reviews.stream()
                .<Callable<Integer>>map(reviewId -> () -> report(reporter, "CUSTOMER", reviewId, "{\"reason\":\"SPAM\"}")
                        .getResponse().getStatus())
                .toList());
        assertThat(statuses).filteredOn(s -> s == 204).hasSize(DAILY_LIMIT);
        assertThat(statuses).filteredOn(s -> s == 429).hasSize(requests - DAILY_LIMIT);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM review_report WHERE reporter_id = ?", Integer.class, reporter))
                .isEqualTo(DAILY_LIMIT);

        // 같은 후기를 한 사람이 한꺼번에 여러 번 신고한다: 한 번만 기록된다
        long another = insertUser(jdbc, "CUSTOMER", "또 다른 신고자");
        long target = reviews.getFirst();
        List<Integer> same = together(java.util.Collections.nCopies(4,
                () -> report(another, "CUSTOMER", target, "{\"reason\":\"ABUSE\"}").getResponse().getStatus()));
        assertThat(same).filteredOn(s -> s == 204).hasSize(1);
        assertThat(same).filteredOn(s -> s == 409).hasSize(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM review_report WHERE review_id = ? AND reporter_id = ?",
                Integer.class, target, another)).isEqualTo(1);
    }

    /** 요청을 같은 순간에 시작해 응답 상태를 모은다. */
    private List<Integer> together(List<Callable<Integer>> calls) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(calls.size())) {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> call : calls) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            for (Future<Integer> future : futures) {
                statuses.add(future.get());
            }
        }
        return statuses;
    }

    @Test
    void 작성자가_후기를_지우면_그_후기의_신고도_함께_지워진다() {
        long author = insertUser(jdbc, "CUSTOMER", "작성자");
        long reviewId = insertReview(jdbc, author, productWithoutReviews(jdbc), 4, "괜찮아요");
        assertThat(report(insertUser(jdbc, "CUSTOMER", "신고자"), "CUSTOMER", reviewId, "{\"reason\":\"FALSE_INFO\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(mvc.delete().uri("/api/reviews/" + reviewId)
                .header("X-User-Id", author).header("X-User-Role", "CUSTOMER"))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(reportCount(reviewId)).isZero();
    }

    private int reportCount(long reviewId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM review_report WHERE review_id = ?", Integer.class, reviewId);
    }

    private MvcTestResult report(long userId, String role, long reviewId, String body) {
        return mvc.post().uri("/api/reviews/" + reviewId + "/reports")
                .header("X-User-Id", userId).header("X-User-Role", role)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
