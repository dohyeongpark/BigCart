package com.bigcart.server.review.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestClock;
import com.bigcart.server.TestClockConfig;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
 * 주문 #1 은 2026-11-28 12:20 에 수령 완료했다. 후기 쓰기는 12-28 까지, 고치기는 2027-02-26 까지다.
 * 시계는 테스트마다 2026-12-10 정오로 맞추고, 기한 테스트만 옮긴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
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

    @Autowired
    TestClock clock;

    @BeforeEach
    void 기한_안으로_시계를_맞춘다() {
        clock.set(LocalDateTime.of(2026, 12, 10, 12, 0));
    }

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

    @Test
    void 쓰기는_배달_완료_30일째_되는_날_끝까지_되고_다음_날부터_REVIEW_WRITE_EXPIRED다() throws Exception {
        clock.set(LocalDateTime.of(2026, 12, 28, 23, 59, 59));
        assertThat(send(CUSTOMER, mvc.get().uri("/api/orders/1"))).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].reviewableUntil").isEqualTo("2026-12-28");
            json.assertThat().extractingPath("$.items[0].reviewable").isEqualTo(true);
        });
        MvcTestResult created = postReview(CUSTOMER, 124, 1, 5, "마지막 날에 써요");
        assertThat(created).hasStatusOk();
        int reviewId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        assertThat(send(CUSTOMER, mvc.delete().uri("/api/reviews/" + reviewId))).hasStatus(HttpStatus.NO_CONTENT);

        clock.set(LocalDateTime.of(2026, 12, 29, 0, 0));
        assertThat(postReview(CUSTOMER, 124, 1, 5, "하루 늦었어요"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("REVIEW_WRITE_EXPIRED");
        // 주문 상세도 같은 판단을 내려 준다: 마지막 날은 그대로 알려 주고 쓸 수 없다고 한다
        assertThat(send(CUSTOMER, mvc.get().uri("/api/orders/1"))).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].reviewableUntil").isEqualTo("2026-12-28");
            json.assertThat().extractingPath("$.items[0].reviewable").isEqualTo(false);
        });
    }

    @Test
    void 고치기는_90일째_되는_날_끝까지_되고_그_뒤에는_REVIEW_EDIT_EXPIRED지만_지울_수는_있다() throws Exception {
        MvcTestResult created = postReview(CUSTOMER, 115, 2, 4, "밥이 촉촉해요");
        assertThat(created).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.editableUntil").isEqualTo("2027-02-26");
            json.assertThat().extractingPath("$.editable").isEqualTo(true);
        });
        int reviewId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        clock.set(LocalDateTime.of(2027, 2, 26, 23, 59, 59));
        assertThat(putReview(CUSTOMER, reviewId, 5, "마지막 날에 고쳐요")).hasStatusOk()
                .bodyJson().extractingPath("$.editable").isEqualTo(true);

        clock.set(LocalDateTime.of(2027, 2, 27, 0, 0));
        assertThat(putReview(CUSTOMER, reviewId, 1, "하루 늦게 고쳐요"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("REVIEW_EDIT_EXPIRED");
        assertThat(send(CUSTOMER, mvc.get().uri("/api/reviews/" + reviewId))).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.content").isEqualTo("마지막 날에 고쳐요");
            json.assertThat().extractingPath("$.editableUntil").isEqualTo("2027-02-26");
            json.assertThat().extractingPath("$.editable").isEqualTo(false);
        });
        // 지우기는 기한이 없다
        assertThat(send(CUSTOMER, mvc.delete().uri("/api/reviews/" + reviewId))).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void 내_후기_한_건을_읽고_남의_후기는_403_없는_후기는_404_로그인이_없으면_401이다() throws Exception {
        MvcTestResult created = postReview(CUSTOMER, 2, 3, 4, "고소해요");
        int reviewId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        assertThat(send(CUSTOMER, mvc.get().uri("/api/reviews/" + reviewId))).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.id").isEqualTo(reviewId);
            json.assertThat().extractingPath("$.productId").isEqualTo(2);
            json.assertThat().extractingPath("$.orderItemId").isEqualTo(3);
            json.assertThat().extractingPath("$.rating").isEqualTo(4);
            json.assertThat().extractingPath("$.content").isEqualTo("고소해요");
        });
        assertThat(send(OTHER_CUSTOMER, mvc.get().uri("/api/reviews/" + reviewId)))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        assertThat(send(CUSTOMER, mvc.get().uri("/api/reviews/999999")))
                .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
        assertThat(mvc.get().uri("/api/reviews/" + reviewId)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(mvc.get().uri("/api/reviews/" + reviewId)
                .header("X-User-Id", 3).header("X-User-Role", "SHOPPER").exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void 주문_상세는_받은_품목에만_후기_기한을_붙이고_이미_쓴_품목은_쓸_수_없다고_알린다() {
        assertThat(postReview(CUSTOMER, 124, 1, 5, "맛있어요")).hasStatusOk();

        assertThat(send(CUSTOMER, mvc.get().uri("/api/orders/1"))).hasStatusOk().bodyJson().satisfies(json -> {
            // 이미 쓴 품목: 마지막 날은 그대로(지우고 다시 쓰는 것도 이날까지), 지금은 쓸 수 없음
            json.assertThat().extractingPath("$.items[0].reviewableUntil").isEqualTo("2026-12-28");
            json.assertThat().extractingPath("$.items[0].reviewable").isEqualTo(false);
            json.assertThat().extractingPath("$.items[1].reviewableUntil").isEqualTo("2026-12-28");
            json.assertThat().extractingPath("$.items[1].reviewable").isEqualTo(true);
        });
        // 주문 #2(수령 완료)의 품절 품목 6 은 받지 않았으므로 기한이 없다
        assertThat(send(CUSTOMER, mvc.get().uri("/api/orders/2"))).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[?(@.orderItemId == 6)].reviewableUntil")
                    .asArray().containsOnlyNulls();
            json.assertThat().extractingPath("$.items[?(@.orderItemId == 6)].reviewable")
                    .asArray().containsExactly(false);
        });
    }

    @Test
    void 후기_본문은_줄을_정리해_저장하고_보이지_않는_글자와_21줄_넘는_글은_INVALID_INPUT이다() throws Exception {
        // 빈 줄 여러 개는 하나로, 윈도우 줄바꿈은 \n 으로, 그림 글자를 잇는 결합자는 그대로
        MvcTestResult created = postReview(CUSTOMER, 124, 1, 5,
                "  국물이 진해요  \\r\\n\\n\\n\\n\\n또 살게요 \\uD83E\\uDD37\\u200D\\u2640\\uFE0F\\n\\n");
        assertThat(created).hasStatusOk().bodyJson().extractingPath("$.content")
                .isEqualTo("국물이 진해요\n\n또 살게요 \uD83E\uDD37\u200D\u2640\uFE0F");
        int reviewId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        for (String bad : new String[] {
                "\\u200B\\u200B",                 // 폭 없는 공백만
                "\\u3164\\u3164",                 // 한글 채움 문자만
                "맛있어요\\u202E요어있맛",          // 글자 방향 뒤집기
                "맛있어요\\u2028- [1점] 별로",      // 줄 구분자
                "맛있어요\\t최고",                  // 탭
                "줄\\n".repeat(20) + "줄",          // 21줄
        }) {
            assertThat(postReview(CUSTOMER, 115, 2, 5, bad)).as(bad)
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
            assertThat(putReview(CUSTOMER, reviewId, 5, bad)).as(bad)
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        }
        // 빈 줄 900개로 밀어내는 글은 거절하지 않고 한 줄만 띄워 저장한다
        assertThat(putReview(CUSTOMER, reviewId, 5, "가" + "\\n".repeat(900) + "나"))
                .hasStatusOk().bodyJson().extractingPath("$.content").isEqualTo("가\n\n나");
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
