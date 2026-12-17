package com.ssafy.bigcart.server.review.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import org.junit.jupiter.api.AfterEach;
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
 * 상품 후기 API 통합 테스트 (실제 MySQL). 핵심 흐름과 주요 예외만 확인한다.
 * 시드: 고객 2 = 김민지. 주문 #1(COMPLETED) 품목 1 = 신라면(상품 124), 품목 2 = 햇반(115), 품목 3 = 아몬드(2), 모두 PICKED.
 * 주문 #2 품목 6 = 계란(61) SOLD_OUT. 시드 후기: 상품 124 는 4개(합 16, 평점 4.0), 상품 2 는 8개(합 35, 평점 4.4).
 * 테스트마다 다른 품목을 쓰고, 끝나면 고객 2 가 쓴 후기를 API 로 지워 평점을 시드 값으로 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class ReviewApiIntegrationTest {

    static final long CUSTOMER = 2;
    static final long OTHER_CUSTOMER = 101;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @AfterEach
    void 고객이_쓴_후기를_지운다() {
        for (long reviewId : jdbc.queryForList("SELECT id FROM review WHERE user_id = ?", Long.class, CUSTOMER)) {
            assertThat(send(CUSTOMER, mvc.delete().uri("/api/reviews/" + reviewId))).hasStatus(HttpStatus.NO_CONTENT);
        }
    }

    @Test
    void 수령한_품목에_후기를_쓰면_목록_맨_앞에_보이고_상품_평점과_후기_수가_다시_계산된다() throws Exception {
        MvcTestResult created = postReview(CUSTOMER, 124, 1, 5, "국물이 진하고 맛있어요");
        assertThat(created).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.productId").isEqualTo(124);
            json.assertThat().extractingPath("$.orderItemId").isEqualTo(1);
            json.assertThat().extractingPath("$.rating").isEqualTo(5);
        });
        int reviewId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        // 로그인 없이 볼 수 있고, 최신순 맨 앞에 가린 이름으로 보인다
        assertThat(mvc.get().uri("/api/products/124/reviews"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.totalElements").isEqualTo(5);
                    json.assertThat().extractingPath("$.content[0].id").isEqualTo(reviewId);
                    json.assertThat().extractingPath("$.content[0].authorNickname").isEqualTo("김○○");
                    json.assertThat().extractingPath("$.content[0].content").isEqualTo("국물이 진하고 맛있어요");
                });
        // 별점 낮은 순: 시드의 3점 후기가 맨 앞 (대소문자 무관)
        assertThat(mvc.get().uri("/api/products/124/reviews?sort=lowest"))
                .hasStatusOk().bodyJson().extractingPath("$.content[0].rating").isEqualTo(3);

        // (16 + 5) / 5 = 4.2
        assertThat(mvc.get().uri("/api/products/124"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.rating").isEqualTo(4.2);
                    json.assertThat().extractingPath("$.reviewCount").isEqualTo(5);
                });

        // 주문 상세 품목에 후기 id 가 붙어 앱이 "후기 수정" 을 보여 줄 수 있다
        assertThat(send(CUSTOMER, mvc.get().uri("/api/orders/1")))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.items[0].orderItemId").isEqualTo(1);
                    json.assertThat().extractingPath("$.items[0].reviewId").isEqualTo(reviewId);
                    json.assertThat().extractingPath("$.items[1].reviewId").isNull();
                });
    }

    @Test
    void 같은_품목에_두_번_쓰면_REVIEW_ALREADY_WRITTEN이고_품절_품목이면_INVALID_STATUS다() {
        assertThat(postReview(CUSTOMER, 115, 2, 4, "밥이 촉촉해요")).hasStatusOk();
        assertThat(postReview(CUSTOMER, 115, 2, 5, "한 번 더"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("REVIEW_ALREADY_WRITTEN");

        assertThat(postReview(CUSTOMER, 61, 6, 5, "받지 못한 계란"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_STATUS");
    }

    @Test
    void 남의_후기는_고치거나_지울_수_없고_본인_후기를_지우면_후기_수가_줄어든다() throws Exception {
        MvcTestResult created = postReview(CUSTOMER, 2, 3, 1, "눅눅했어요");
        assertThat(created).hasStatusOk();
        int reviewId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        // (35 + 1) / 9 = 4.0
        assertProductStats(2, 4.0, 9);

        assertThat(putReview(OTHER_CUSTOMER, reviewId, 5, "남이 고침"))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        assertThat(send(OTHER_CUSTOMER, mvc.delete().uri("/api/reviews/" + reviewId)))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");

        assertThat(putReview(CUSTOMER, reviewId, 3, "다시 먹어 보니 괜찮아요"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.rating").isEqualTo(3);
                    json.assertThat().extractingPath("$.content").isEqualTo("다시 먹어 보니 괜찮아요");
                });
        // (35 + 3) / 9 = 4.22 → 4.2
        assertProductStats(2, 4.2, 9);

        assertThat(send(CUSTOMER, mvc.delete().uri("/api/reviews/" + reviewId))).hasStatus(HttpStatus.NO_CONTENT);
        // 시드 값으로 돌아온다: 35 / 8 = 4.375 → 4.4
        assertProductStats(2, 4.4, 8);
        assertThat(mvc.get().uri("/api/products/2/reviews?size=100"))
                .hasStatusOk().bodyJson().extractingPath("$.content[*].id").asArray().doesNotContain(reviewId);
    }

    @Test
    void 작성자에게_닉네임이_있으면_닉네임을_없으면_가린_이름을_보여준다() {
        jdbc.update("UPDATE users SET nickname = '라면러버' WHERE id = 101");
        try {
            // 상품 124 시드 후기 최신순: 정하늘(101) → 송예린(107)
            assertThat(mvc.get().uri("/api/products/124/reviews"))
                    .hasStatusOk().bodyJson().satisfies(json -> {
                        json.assertThat().extractingPath("$.content[0].authorNickname").isEqualTo("라면러버");
                        json.assertThat().extractingPath("$.content[1].authorNickname").isEqualTo("송○○");
                    });
            // 상품 상세의 최신 후기도 같은 이름을 보여준다
            assertThat(mvc.get().uri("/api/products/124"))
                    .hasStatusOk().bodyJson().extractingPath("$.reviews[0].authorNickname").isEqualTo("라면러버");
        } finally {
            jdbc.update("UPDATE users SET nickname = NULL WHERE id = 101");
        }
    }

    // ---- 도우미 ----

    private void assertProductStats(long productId, double rating, int reviewCount) {
        assertThat(mvc.get().uri("/api/products/" + productId))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.rating").isEqualTo(rating);
                    json.assertThat().extractingPath("$.reviewCount").isEqualTo(reviewCount);
                });
    }

    private MvcTestResult postReview(long userId, long productId, long orderItemId, int rating, String content) {
        return send(userId, mvc.post().uri("/api/products/" + productId + "/reviews")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderItemId\":" + orderItemId + ",\"rating\":" + rating + ",\"content\":\"" + content + "\"}"));
    }

    private MvcTestResult putReview(long userId, long reviewId, int rating, String content) {
        return send(userId, mvc.put().uri("/api/reviews/" + reviewId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":" + rating + ",\"content\":\"" + content + "\"}"));
    }

    private MvcTestResult send(long userId, MockMvcTester.MockMvcRequestBuilder request) {
        return request.header("X-User-Id", userId).header("X-User-Role", "CUSTOMER").exchange();
    }
}
