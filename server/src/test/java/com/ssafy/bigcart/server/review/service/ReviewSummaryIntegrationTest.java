package com.ssafy.bigcart.server.review.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import com.ssafy.bigcart.server.review.client.ReviewSummaryClient;
import com.ssafy.bigcart.server.review.client.ReviewSummaryException;
import com.ssafy.bigcart.server.review.dto.GeneratedSummaryDto;
import com.ssafy.bigcart.server.review.dto.ReviewInputDto;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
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
    void 요약_생성이_실패하면_한_번_재시도하고_10분_동안은_다시_부르지_않는다() {
        long productId = insertProductWithReviews(5, FAIL_MARKER);
        int before = fakeClient.failedCalls.get();

        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.failedCalls.get() - before).isEqualTo(2);
        assertThat(generator.generateNow(productId)).isFalse();
        assertThat(fakeClient.failedCalls.get() - before).as("10분 안에는 모델을 다시 부르지 않는다").isEqualTo(2);
        // 상세는 요약 없이 정상 응답한다
        assertThat(mvc.get().uri("/api/products/" + productId))
                .hasStatusOk().bodyJson().extractingPath("$.reviewSummary").isNull();
        assertThat(summaryCount(productId)).isZero();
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
