package com.bigcart.server.review.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.review.client.ReviewSummaryClient;
import com.bigcart.server.review.client.ReviewSummaryException;
import com.bigcart.server.review.dto.GeneratedSummaryDto;
import com.bigcart.server.review.dto.ReviewInputDto;
import com.bigcart.server.review.report.service.ReviewReportService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * A02 후기 요약 통합 테스트 (실제 MySQL, 가짜 요약 클라이언트). 실제 AI API 는 부르지 않는다.
 * 테스트마다 상품을 새로 만들어 서로 영향을 주지 않게 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, ReviewSummaryIntegrationTest.FakeClientConfig.class})
class ReviewSummaryIntegrationTest {

    /** 이 글자가 든 후기가 있으면 가짜 클라이언트가 실패한다. */
    static final String FAIL_MARKER = "실패유도";
    /** 이 글자가 든 후기가 있으면 가짜 클라이언트가 저장할 수 없는 요약(200자를 넘는 제품 특징)을 돌려준다. */
    static final String UNSAVABLE_MARKER = "저장실패유도";
    /** 시드의 후기 작성자. 테스트 후기는 이 회원이 쓴 것으로 넣는다. */
    static final long REVIEWER = 101;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeClientConfig {
        @Bean
        @Primary
        FakeClient fakeClient() {
            return new FakeClient();
        }
    }

    static class FakeClient implements ReviewSummaryClient {
        final AtomicInteger calls = new AtomicInteger();
        final AtomicInteger failedCalls = new AtomicInteger();

        @Override
        public GeneratedSummaryDto summarize(String productName, List<ReviewInputDto> reviews) {
            calls.incrementAndGet();
            if (reviews.stream().anyMatch(r -> r.content().contains(FAIL_MARKER))) {
                failedCalls.incrementAndGet();
                throw new ReviewSummaryException("가짜 실패");
            }
            if (reviews.stream().anyMatch(r -> r.content().contains(UNSAVABLE_MARKER))) {
                return new GeneratedSummaryDto("가".repeat(201), "아무 분");
            }
            return new GeneratedSummaryDto(productName + "는 고소해요\n양이 많아서 나눠 담아요", "간식을 자주 먹는 분");
        }

        @Override
        public String modelName() {
            return "fake-model";
        }
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ReviewSummaryGenerator generator;

    @Autowired
    FakeClient fakeClient;

    @Autowired
    ReviewSummaryCallGuard guard;

    @Autowired
    ReviewReportService reportService;

    @BeforeEach
    void 차단기와_오늘_호출_수를_처음으로_돌린다() {
        guard.reset();
        jdbc.update("DELETE FROM review_summary_daily_call");
    }

    @Test
    void 후기가_5개_이상이면_요약을_비동기로_만들어_저장하고_상세에_보여_준다() throws Exception {
        long productId = insertProductWithReviews(6, "고소해요");

        // 첫 조회는 캐시가 없어 null 을 바로 주고, 뒤에서 요약을 만든다
        assertThat(mvc.get().uri("/api/products/" + productId))
                .hasStatusOk().bodyJson().extractingPath("$.reviewSummary").isNull();
        waitForSummary(productId);

        assertThat(mvc.get().uri("/api/products/" + productId))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.reviewSummary.features")
                            .isEqualTo("테스트 견과는 고소해요\n양이 많아서 나눠 담아요");
                    json.assertThat().extractingPath("$.reviewSummary.recommendedFor").isEqualTo("간식을 자주 먹는 분");
                    json.assertThat().extractingPath("$.reviewSummary.analyzedCount").isEqualTo(6);
                });
        assertThat(jdbc.queryForObject("SELECT model FROM review_summary WHERE product_id = ?", String.class, productId))
                .isEqualTo("fake-model");
    }

    @Test
    void 후기가_4개_이하면_요약을_만들지_않는다() {
        long productId = insertProductWithReviews(4, "맛있어요");

        assertThat(mvc.get().uri("/api/products/" + productId))
                .hasStatusOk().bodyJson().extractingPath("$.reviewSummary").isNull();
        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(summaryCount(productId)).isZero();
    }

    @Test
    void 같은_상품_요약_작업이_두_번_돌아도_모델은_한_번만_부른다() {
        // 상세를 여러 번 열면 같은 상품 작업이 큐에 쌓인다. 앞 작업이 요약을 저장했으면 뒤 작업은 건너뛴다
        long productId = insertProductWithReviews(5, "신선해요");
        int before = fakeClient.calls.get();

        assertThat(generator.generateNow(productId)).isTrue();
        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.calls.get() - before).isEqualTo(1);
    }

    @Test
    void 요약_생성이_실패하면_한_번_재시도하고_실패를_DB에_적어_10분_동안은_다시_부르지_않는다() {
        long productId = insertProductWithReviews(5, FAIL_MARKER);
        int before = fakeClient.failedCalls.get();

        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.failedCalls.get() - before).isEqualTo(2);
        assertThat(failCount(productId)).isEqualTo(1);
        assertThat(minutesUntilRetry(productId)).isBetween(9, 10);

        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.failedCalls.get() - before).as("10분 안에는 모델을 다시 부르지 않는다").isEqualTo(2);
        // 상세는 요약 없이 정상 응답하고, 상세를 열어도 대기열에 넣지 않는다
        assertThat(mvc.get().uri("/api/products/" + productId))
                .hasStatusOk().bodyJson().extractingPath("$.reviewSummary").isNull();
        assertThat(summaryCount(productId)).isZero();
        assertThat(fakeClient.failedCalls.get() - before).isEqualTo(2);
    }

    @Test
    void 실패가_이어지면_다시_해_보는_간격이_두_배로_늘고_성공하면_실패_기록이_지워진다() {
        long productId = insertProductWithReviews(5, FAIL_MARKER);
        assertThat(generator.generateNow(productId)).isFalse();

        // 10분이 지났다
        jdbc.update("UPDATE review_summary_state SET retry_after = NOW() - INTERVAL 1 SECOND WHERE product_id = ?", productId);
        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(failCount(productId)).isEqualTo(2);
        assertThat(minutesUntilRetry(productId)).isBetween(19, 20);

        // 후기가 바뀌어 이번에는 성공한다
        jdbc.update("UPDATE review SET content = '고소해요' WHERE product_id = ?", productId);
        jdbc.update("UPDATE review_summary_state SET retry_after = NOW() - INTERVAL 1 SECOND WHERE product_id = ?", productId);
        assertThat(generator.generateNow(productId)).isTrue();
        assertThat(failCount(productId)).isZero();
        assertThat(jdbc.queryForObject("SELECT retry_after IS NULL FROM review_summary_state WHERE product_id = ?",
                Boolean.class, productId)).isTrue();
    }

    @Test
    void 저장_단계에서_실패해도_실패로_세어_다음_조회_때_곧바로_다시_부르지_않는다() {
        long productId = insertProductWithReviews(5, UNSAVABLE_MARKER);
        int before = fakeClient.calls.get();

        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.calls.get() - before).isEqualTo(2);
        assertThat(summaryCount(productId)).isZero();
        assertThat(failCount(productId)).isEqualTo(1);

        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.calls.get() - before).isEqualTo(2);
    }

    @Test
    void 후기를_고치면_요약을_다시_만들고_같은_상품은_10분_안에_두_번_만들지_않는다() {
        long productId = insertProductWithReviews(5, "신선해요");
        assertThat(generator.generateNow(productId)).isTrue();
        int before = fakeClient.calls.get();
        long reviewId = jdbc.queryForObject("SELECT MIN(id) FROM review WHERE product_id = ?", Long.class, productId);

        assertThat(mvc.put().uri("/api/reviews/" + reviewId)
                .header("X-User-Id", REVIEWER).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON).content("{\"rating\":1,\"content\":\"다시 먹어 보니 별로예요\"}")
                .exchange()).hasStatusOk();
        assertThat(jdbc.queryForObject("SELECT change_seq FROM review_summary_state WHERE product_id = ?",
                Long.class, productId)).isEqualTo(1);

        // 방금 만든 요약이라 아직 다시 만들지 않는다(후기를 계속 고쳐 호출을 늘리지 못한다)
        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.calls.get() - before).isZero();

        makeSummaryOld(productId);
        assertThat(generator.generateNow(productId)).isTrue();
        assertThat(fakeClient.calls.get() - before).isEqualTo(1);
        // 반영했으므로 더 만들지 않는다
        makeSummaryOld(productId);
        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.calls.get() - before).isEqualTo(1);
    }

    @Test
    void 후기를_지워_수가_줄면_요약을_다시_만들고_5개_아래로_내려가면_요약을_보여_주지_않는다() {
        long productId = insertProductWithReviews(6, "신선해요");
        assertThat(generator.generateNow(productId)).isTrue();
        makeSummaryOld(productId);
        int before = fakeClient.calls.get();

        deleteOneReview(productId);
        assertThat(generator.generateNow(productId)).isTrue();
        assertThat(fakeClient.calls.get() - before).isEqualTo(1);
        assertThat(mvc.get().uri("/api/products/" + productId))
                .hasStatusOk().bodyJson().extractingPath("$.reviewSummary.analyzedCount").isEqualTo(5);

        deleteOneReview(productId);
        makeSummaryOld(productId);
        assertThat(mvc.get().uri("/api/products/" + productId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.reviewCount").isEqualTo(4);
            json.assertThat().extractingPath("$.reviewSummary").isNull();
        });
        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.calls.get() - before).isEqualTo(1);
    }

    @Test
    void 관리자가_후기를_지워도_요약을_다시_만든다() {
        long productId = insertProductWithReviews(6, "신선해요");
        assertThat(generator.generateNow(productId)).isTrue();
        makeSummaryOld(productId);
        int before = fakeClient.calls.get();
        long reviewId = jdbc.queryForObject("SELECT MIN(id) FROM review WHERE product_id = ?", Long.class, productId);
        long adminId = new SimpleJdbcInsert(jdbc).withTableName("users")
                .usingColumns("email", "password_hash", "name", "phone", "role")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("email", "admin-" + System.nanoTime() + "@bigcart.test",
                        "password_hash", "x", "name", "관리자", "phone", "010-0000-9999", "role", "ADMIN"))
                .longValue();

        assertThat(reportService.remove(reviewId, adminId, "광고 글이에요")).isTrue();

        // 작성자가 지울 때와 같이 평점·후기 수가 다시 계산되고 다시 만들라는 표시가 남는다
        assertThat(jdbc.queryForObject("SELECT review_count FROM product WHERE id = ?", Integer.class, productId))
                .isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT change_seq FROM review_summary_state WHERE product_id = ?",
                Long.class, productId)).isEqualTo(1);
        assertThat(generator.generateNow(productId)).isTrue();
        assertThat(fakeClient.calls.get() - before).isEqualTo(1);
        assertThat(mvc.get().uri("/api/products/" + productId))
                .hasStatusOk().bodyJson().extractingPath("$.reviewSummary.analyzedCount").isEqualTo(5);
        // 반영했으므로 더 만들지 않는다
        makeSummaryOld(productId);
        assertThat(generator.generateNow(productId)).isFalse();
    }

    @Test
    void 요약을_만드는_사이에_후기가_고쳐지면_다음에_한_번_더_만든다() {
        // 생성 작업이 change_seq 를 읽은 뒤에 후기가 고쳐진 경우: 저장된 요약은 옛 값을 반영한 것으로 남는다
        long productId = insertProductWithReviews(5, "신선해요");
        assertThat(generator.generateNow(productId)).isTrue();
        jdbc.update("UPDATE review_summary_state SET change_seq = summarized_seq + 1 WHERE product_id = ?", productId);
        makeSummaryOld(productId);

        assertThat(generator.generateNow(productId)).isTrue();
        assertThat(jdbc.queryForObject("SELECT summarized_seq = change_seq FROM review_summary_state WHERE product_id = ?",
                Boolean.class, productId)).isTrue();
    }

    @Test
    void 하루_호출_상한에_닿으면_모델을_부르지_않고_실패로도_세지_않는다() {
        long productId = insertProductWithReviews(5, "신선해요");
        int before = fakeClient.calls.get();
        jdbc.update("INSERT INTO review_summary_daily_call (call_date, call_count) VALUES (?, 1000)",
                LocalDate.now(ZoneId.of("Asia/Seoul")));

        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.calls.get() - before).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM review_summary_state WHERE product_id = ?",
                Integer.class, productId)).isZero();
        // 상한에 닿은 것을 기억해 그날은 DB 도 다시 보지 않는다
        assertThat(guard.isOpenForCalls()).isFalse();

        // 다음 날(행이 없다)에는 다시 만든다
        jdbc.update("DELETE FROM review_summary_daily_call");
        guard.reset();
        assertThat(generator.generateNow(productId)).isTrue();
        assertThat(jdbc.queryForObject("SELECT call_count FROM review_summary_daily_call WHERE call_date = ?",
                Integer.class, LocalDate.now(ZoneId.of("Asia/Seoul")))).isEqualTo(1);
    }

    @Test
    void 호출은_재시도까지_한_번씩_센다() {
        long productId = insertProductWithReviews(5, FAIL_MARKER);
        generator.generateNow(productId);
        assertThat(jdbc.queryForObject("SELECT call_count FROM review_summary_daily_call WHERE call_date = ?",
                Integer.class, LocalDate.now(ZoneId.of("Asia/Seoul")))).isEqualTo(2);
    }

    @Test
    void 상품을_가리지_않고_다섯_번_연달아_실패하면_다른_상품도_만들지_않는다() {
        for (int i = 0; i < 5; i++) {
            assertThat(generator.generateNow(insertProductWithReviews(5, FAIL_MARKER))).isFalse();
        }
        long healthy = insertProductWithReviews(5, "신선해요");
        int before = fakeClient.calls.get();

        assertThat(generator.generateNow(healthy)).as("차단기가 열려 있다").isFalse();
        assertThat(fakeClient.calls.get() - before).isZero();
        // 상세를 열어도 대기열에 넣지 않는다
        assertThat(mvc.get().uri("/api/products/" + healthy)).hasStatus(HttpStatus.OK);
        assertThat(guard.enter(healthy)).as("대기열에 들어가 있지 않다").isTrue();
        guard.leave(healthy);

        guard.reset();   // 멈춘 시간이 지났다
        assertThat(generator.generateNow(healthy)).isTrue();
    }

    @Test
    void 같은_상품은_대기열에_한_번만_들어간다() {
        assertThat(guard.enter(77)).isTrue();
        assertThat(guard.enter(77)).isFalse();
        guard.leave(77);
        assertThat(guard.enter(77)).isTrue();
        guard.leave(77);
    }

    // ---- 도우미 ----

    private long insertProductWithReviews(int reviewCount, String content) {
        long productId = new SimpleJdbcInsert(jdbc).withTableName("product")
                .usingColumns("name", "category", "zone", "price", "unit_desc")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("name", "테스트 견과", "category", "견과류", "zone", "상온",
                        "price", 10000, "unit_desc", "1kg"))
                .longValue();
        for (int i = 0; i < reviewCount; i++) {
            jdbc.update("INSERT INTO review (user_id, product_id, rating, content, is_seed) VALUES (101, ?, 5, ?, TRUE)",
                    productId, content + " " + i);
        }
        return productId;
    }

    private void deleteOneReview(long productId) {
        long reviewId = jdbc.queryForObject("SELECT MIN(id) FROM review WHERE product_id = ?", Long.class, productId);
        assertThat(mvc.delete().uri("/api/reviews/" + reviewId)
                .header("X-User-Id", REVIEWER).header("X-User-Role", "CUSTOMER").exchange())
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    /** 요약을 만든 지 11분이 지난 것으로 만든다(같은 상품을 다시 만드는 최소 간격 10분). */
    private void makeSummaryOld(long productId) {
        jdbc.update("UPDATE review_summary SET updated_at = NOW() - INTERVAL 11 MINUTE WHERE product_id = ?", productId);
    }

    private int failCount(long productId) {
        return jdbc.queryForObject("SELECT fail_count FROM review_summary_state WHERE product_id = ?",
                Integer.class, productId);
    }

    private int minutesUntilRetry(long productId) {
        return jdbc.queryForObject(
                "SELECT TIMESTAMPDIFF(MINUTE, NOW(), retry_after) FROM review_summary_state WHERE product_id = ?",
                Integer.class, productId);
    }

    private int summaryCount(long productId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM review_summary WHERE product_id = ?", Integer.class, productId);
    }

    /** 비동기 생성이 끝날 때까지 최대 5초 기다린다. */
    private void waitForSummary(long productId) throws InterruptedException {
        for (int i = 0; i < 50 && summaryCount(productId) == 0; i++) {
            Thread.sleep(100);
        }
        assertThat(summaryCount(productId)).as("비동기 요약이 저장돼야 한다").isEqualTo(1);
    }
}
